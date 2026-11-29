package wlv.ac.uk.inknote.ui.editor;

import android.app.Application;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModelStore;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import wlv.ac.uk.inknote.utils.AppExecutors;
import wlv.ac.uk.inknote.utils.CameraCaptureFiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Uses real provider destinations and owned queues; never launches a camera app. */
@RunWith(AndroidJUnit4.class)
public final class CameraCaptureViewModelTest {
    private Application application;
    private AppExecutors executors;
    private CameraCaptureFiles files;
    private final List<ViewModelStore> stores = new ArrayList<>();
    private final List<Uri> destinations = new ArrayList<>();

    @Before public void setUp() {
        application = (Application) InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
        executors = new AppExecutors();
        files = new CameraCaptureFiles(application);
    }

    @After public void tearDown() throws Exception {
        onMain(() -> {
            for (ViewModelStore store : stores) store.clear();
        });
        executors.io().submit(() -> {
            for (Uri destination : destinations) files.delete(destination);
            return null;
        }).get(10, TimeUnit.SECONDS);
        executors.io().shutdown();
        assertTrue(executors.io().awaitTermination(10, TimeUnit.SECONDS));
    }

    @Test public void cancellationDeletesOriginalAndAllowsAnotherCapture() throws Exception {
        CameraCaptureViewModel model = newModel(new SavedStateHandle());
        Uri destination = prepare(model);
        onMain(() -> {
            assertEquals(destination, model.consumeLaunch());
            assertNull(model.getState().getValue().launchUri);
            assertNull(model.onCaptureResult(false));
            assertFalse(model.getState().getValue().busy);
        });
        settleQueues();
        assertMissing(destination);
        assertNotNull(prepare(model));
    }

    @Test public void restoredCapturedResultWaitsForImportWithoutLaunchingAgain() throws Exception {
        SavedStateHandle initialHandle = new SavedStateHandle();
        CameraCaptureViewModel original = newModel(initialHandle);
        Uri destination = prepare(original);
        onMain(() -> assertEquals(destination, original.consumeLaunch()));

        SavedStateHandle launchedHandle = snapshot(initialHandle);
        CameraCaptureViewModel restoredWhileCameraOpen = newModel(launchedHandle);
        onMain(() -> {
            assertNull(restoredWhileCameraOpen.getState().getValue().launchUri);
            assertTrue(restoredWhileCameraOpen.getState().getValue().busy);
            assertEquals(destination, restoredWhileCameraOpen.onCaptureResult(true));
            assertEquals(destination, restoredWhileCameraOpen.getState().getValue().capturedUri);
            assertFalse(restoredWhileCameraOpen.getState().getValue().importing);
        });

        CameraCaptureViewModel restoredBeforeEditorLoaded = newModel(snapshot(launchedHandle));
        onMain(() -> {
            assertNull(restoredBeforeEditorLoaded.getState().getValue().launchUri);
            assertEquals(destination, restoredBeforeEditorLoaded.getState().getValue().capturedUri);
            assertEquals(destination, restoredBeforeEditorLoaded.consumeCapturedPhoto());
            assertNull(restoredBeforeEditorLoaded.consumeCapturedPhoto());
            assertTrue(restoredBeforeEditorLoaded.getState().getValue().importing);
        });
        try (InputStream input = application.getContentResolver().openInputStream(destination)) {
            assertNotNull("Keep the original available for import/retry.", input);
        }
        onMain(restoredBeforeEditorLoaded::onImportFinished);
        settleQueues();
        assertMissing(destination);
    }

    @Test public void providerAllowsCaptureOutputButRejectsOtherCacheFiles() throws Exception {
        Uri destination = executors.io().submit(files::create).get(10, TimeUnit.SECONDS);
        destinations.add(destination);
        assertEquals(application.getPackageName() + ".camera", destination.getAuthority());
        try (OutputStream output = application.getContentResolver().openOutputStream(destination)) {
            assertNotNull(output);
            output.write(new byte[]{1, 2, 3});
        }
        try (InputStream input = application.getContentResolver().openInputStream(destination)) {
            assertNotNull(input);
            assertEquals(1, input.read());
        }
        File privateFile = new File(application.getCacheDir(), "private-database.db");
        try {
            FileProvider.getUriForFile(application, application.getPackageName() + ".camera", privateFile);
            fail("Only the camera_capture subdirectory should be shareable.");
        } catch (IllegalArgumentException expected) {
            // The provider must not expose the rest of the app's cache.
        }
        executors.io().submit(() -> {
            files.delete(Uri.parse("content://" + application.getPackageName()
                    + ".camera/camera_capture/%2E%2E%2Fprivate-database.db"));
            return null;
        }).get(10, TimeUnit.SECONDS);
        try (InputStream input = application.getContentResolver().openInputStream(destination)) {
            assertNotNull("An unrelated cleanup request must not delete the capture.", input);
        }
    }

    private Uri prepare(CameraCaptureViewModel model) throws Exception {
        onMain(model::prepare);
        Uri uri = awaitValue(model.getState(), state -> state.launchUri != null).launchUri;
        destinations.add(uri);
        return uri;
    }

    private CameraCaptureViewModel newModel(SavedStateHandle handle) {
        AtomicReference<CameraCaptureViewModel> result = new AtomicReference<>();
        onMain(() -> {
            CameraCaptureViewModel model = new CameraCaptureViewModel(
                    application, handle, executors, files);
            ViewModelStore store = new ViewModelStore();
            store.put("camera", model);
            stores.add(store);
            result.set(model);
        });
        return result.get();
    }

    private static SavedStateHandle snapshot(SavedStateHandle source) {
        AtomicReference<SavedStateHandle> result = new AtomicReference<>();
        onMain(() -> {
            Map<String, Object> values = new HashMap<>();
            for (String key : source.keys()) values.put(key, source.get(key));
            result.set(new SavedStateHandle(values));
        });
        return result.get();
    }

    private static <T> T awaitValue(LiveData<T> data, Predicate<T> ready) throws Exception {
        CountDownLatch delivered = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        Observer<T> observer = value -> {
            if (value != null && ready.test(value)) {
                result.set(value);
                delivered.countDown();
            }
        };
        onMain(() -> data.observeForever(observer));
        try {
            assertTrue("Camera destination was not ready.", delivered.await(10, TimeUnit.SECONDS));
            return result.get();
        } finally {
            onMain(() -> data.removeObserver(observer));
        }
    }

    private void settleQueues() throws Exception {
        onMain(() -> { });
        executors.io().submit(() -> { }).get(10, TimeUnit.SECONDS);
        onMain(() -> { });
    }

    private void assertMissing(Uri destination) throws Exception {
        try (InputStream ignored = application.getContentResolver().openInputStream(destination)) {
            fail("The temporary capture should have been deleted.");
        } catch (FileNotFoundException expected) {
            // Cancellation/import completion removes the original.
        }
    }

    private static void onMain(Runnable work) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(work);
    }
}
