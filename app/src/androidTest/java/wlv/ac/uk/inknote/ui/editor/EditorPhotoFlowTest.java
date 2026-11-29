package wlv.ac.uk.inknote.ui.editor;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.data.local.InkNoteDbHelper;
import wlv.ac.uk.inknote.data.repository.BlogPostRepository;
import wlv.ac.uk.inknote.model.BlogPost;
import wlv.ac.uk.inknote.services.BlogPostService;
import wlv.ac.uk.inknote.ui.MainActivity;
import wlv.ac.uk.inknote.utils.AppExecutors;
import wlv.ac.uk.inknote.utils.AttachmentFiles;
import wlv.ac.uk.inknote.utils.ServiceResult;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Exercises source selection and camera results without relying on an installed camera UI. */
@RunWith(AndroidJUnit4.class)
public final class EditorPhotoFlowTest {
    private static final String TITLE = "Photo flow fixture";
    private static final String BODY = "Keep this message while choosing a photo.";
    private Application application;
    private Instrumentation instrumentation;
    private File testDirectory;
    private InkNoteDbHelper helper;
    private BlogPostService service;
    private AppExecutors executors;
    private ActivityScenario<MainActivity> scenario;
    private EditorViewModel model;
    private Instrumentation.ActivityMonitor cameraMonitor;

    @Before
    public void setUp() {
        instrumentation = InstrumentationRegistry.getInstrumentation();
        application = (Application) instrumentation.getTargetContext().getApplicationContext();
        testDirectory = new File(application.getCacheDir(), "editor-photo-test-" + UUID.randomUUID());
        assertTrue(new File(testDirectory, "files").mkdirs());
        Context isolated = new PhotoDatabaseContext(application, testDirectory);
        helper = new InkNoteDbHelper(isolated);
        service = new BlogPostService(new BlogPostRepository(helper), new AttachmentFiles(isolated));
        executors = new AppExecutors();
    }

    @After
    public void tearDown() throws Exception {
        if (cameraMonitor != null) instrumentation.removeMonitor(cameraMonitor);
        if (scenario != null) scenario.close();
        if (executors != null) {
            executors.io().shutdown();
            assertTrue(executors.io().awaitTermination(10, TimeUnit.SECONDS));
        }
        if (helper != null) helper.close();
        deleteTree(testDirectory);
    }

    @Test
    public void photoSourceChooserOffersGalleryAndCameraAndCancelKeepsDocument() {
        openEditor();
        scenario.onActivity(activity -> {
            assertTrue(activity.findViewById(R.id.add_photo).performClick());
        });
        scenario.onActivity(activity -> {
            View dialog = sourceDialog();
            ListView choices = findInTree(dialog, ListView.class);
            assertNotNull(choices);
            assertEquals(2, choices.getAdapter().getCount());
            assertEquals(activity.getString(R.string.editor_choose_photo),
                    choices.getAdapter().getItem(0).toString());
            assertEquals(activity.getString(R.string.editor_take_photo),
                    choices.getAdapter().getItem(1).toString());
            View cancel = dialog.findViewById(android.R.id.button2);
            assertNotNull(cancel);
            assertTrue(cancel.performClick());
            assertEquals(TITLE, ((EditText) activity.findViewById(R.id.title_input)).getText().toString());
            assertEquals(BODY, ((EditText) activity.findViewById(R.id.body_input)).getText().toString());
            assertFalse(model.getState().getValue().pendingPhoto);
            assertEquals(null, model.getState().getValue().photoPath);
        });
    }

    @Test
    public void cancellingCameraReturnsToEditorWithoutChangingMessage() throws Exception {
        CountDownLatch cameraStarted = interceptCamera(false, null);
        openEditor();
        chooseCamera();
        assertTrue("The camera option must launch image capture.", cameraStarted.await(10, TimeUnit.SECONDS));
        instrumentation.waitForIdleSync();
        scenario.onActivity(activity -> {
            assertTrue(activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container)
                    instanceof EditorFragment);
            assertEquals(BODY, ((EditText) activity.findViewById(R.id.body_input)).getText().toString());
            assertFalse(model.getState().getValue().pendingPhoto);
            assertFalse(model.getState().getValue().photoBusy);
            assertEquals(null, model.getState().getValue().photoPath);
        });
    }

    @Test
    public void successfulCameraResultImportsFullPhotoAndKeepsItAfterRecreation() throws Exception {
        Bitmap photo = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888);
        photo.eraseColor(Color.MAGENTA);
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        assertTrue(photo.compress(Bitmap.CompressFormat.JPEG, 90, encoded));
        photo.recycle();
        CountDownLatch cameraStarted = interceptCamera(true, encoded.toByteArray());

        openEditor();
        chooseCamera();
        assertTrue("The camera option must launch image capture.", cameraStarted.await(10, TimeUnit.SECONDS));
        awaitValue(model.getState(), state -> state != null
                && state.photoPath != null && !state.photoBusy && !state.pendingPhoto);
        AtomicReference<Long> postId = new AtomicReference<>();
        scenario.onActivity(activity -> {
            postId.set(model.getState().getValue().postId);
            assertEquals(View.VISIBLE, activity.findViewById(R.id.photo_section).getVisibility());
            assertEquals(BODY, ((EditText) activity.findViewById(R.id.body_input)).getText().toString());
        });
        ServiceResult<BlogPost> saved = executors.io().submit(
                () -> service.getPostById(postId.get())).get(10, TimeUnit.SECONDS);
        assertTrue(saved.isSuccess());
        assertTrue("The camera image must be retained in the message, not just previewed.",
                saved.getData().hasAttachment());
        assertEquals(BODY, saved.getData().getBody());

        scenario.recreate();
        scenario.onActivity(activity -> {
            assertTrue(activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container)
                    instanceof EditorFragment);
            assertEquals(View.VISIBLE, activity.findViewById(R.id.photo_section).getVisibility());
            assertEquals(BODY, ((EditText) activity.findViewById(R.id.body_input)).getText().toString());
        });
    }

    private void openEditor() {
        AtomicReference<EditorViewModel> injected = new AtomicReference<>();
        scenario = ActivityScenario.launch(MainActivity.class);
        scenario.onActivity(activity -> {
            FragmentManager manager = activity.getSupportFragmentManager();
            manager.executePendingTransactions();
            manager.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
                @Override public void onFragmentPreCreated(
                        @NonNull FragmentManager fragmentManager, @NonNull Fragment fragment,
                        @Nullable Bundle savedInstanceState) {
                    if (!(fragment instanceof EditorFragment)) return;
                    ViewModelProvider.Factory factory = new ViewModelProvider.Factory() {
                        @NonNull @Override
                        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                            EditorViewModel editor = new EditorViewModel(
                                    application, new SavedStateHandle(), service, executors);
                            injected.set(editor);
                            return modelClass.cast(editor);
                        }
                    };
                    new ViewModelProvider(fragment, factory).get(EditorViewModel.class);
                }
            }, false);
            manager.beginTransaction()
                    .replace(R.id.fragment_container, EditorFragment.newInstance(0L)).commitNow();
            ((EditText) activity.findViewById(R.id.title_input)).setText(TITLE);
            ((EditText) activity.findViewById(R.id.body_input)).setText(BODY);
        });
        model = injected.get();
        assertNotNull(model);
    }

    private void chooseCamera() {
        scenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.add_photo).performClick()));
        scenario.onActivity(activity -> {
            ListView choices = findInTree(sourceDialog(), ListView.class);
            assertNotNull(choices);
            assertTrue(choices.performItemClick(choices.getChildAt(1), 1,
                    choices.getAdapter().getItemId(1)));
        });
    }

    private CountDownLatch interceptCamera(boolean successful, byte[] jpeg) {
        CountDownLatch started = new CountDownLatch(1);
        cameraMonitor = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (!MediaStore.ACTION_IMAGE_CAPTURE.equals(intent.getAction())) return null;
                Uri output = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
                assertNotNull("Camera capture must use a full-size output URI.", output);
                assertEquals("content", output.getScheme());
                if (successful) {
                    try (OutputStream stream = application.getContentResolver().openOutputStream(output)) {
                        assertNotNull(stream);
                        stream.write(jpeg);
                    } catch (Exception failure) {
                        throw new AssertionError("The camera must be able to write its output URI.", failure);
                    }
                }
                started.countDown();
                return new Instrumentation.ActivityResult(
                        successful ? Activity.RESULT_OK : Activity.RESULT_CANCELED, null);
            }
        };
        instrumentation.addMonitor(cameraMonitor);
        return started;
    }

    private static View sourceDialog() {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (findInTree(root, ListView.class) != null
                    && root.findViewById(android.R.id.button2) != null) return root;
        }
        throw new AssertionError("The photo source chooser must be visible.");
    }

    private static <T extends View> T findInTree(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                T found = findInTree(group.getChildAt(index), type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T> void awaitValue(LiveData<T> data, Predicate<T> ready) throws InterruptedException {
        CountDownLatch delivered = new CountDownLatch(1);
        Observer<T> observer = value -> {
            if (ready.test(value)) delivered.countDown();
        };
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> data.observeForever(observer));
        try {
            assertTrue("The camera result was not imported.", delivered.await(10, TimeUnit.SECONDS));
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> data.removeObserver(observer));
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        assertTrue(file.delete());
    }

    private static final class PhotoDatabaseContext extends ContextWrapper {
        private final File directory;
        PhotoDatabaseContext(Context base, File directory) {
            super(base);
            this.directory = directory;
        }
        @Override public Context getApplicationContext() { return this; }
        @Override public File getFilesDir() { return new File(directory, "files"); }
        @Override public File getDatabasePath(String name) { return new File(directory, name); }
        @Override public SQLiteDatabase openOrCreateDatabase(
                String name, int mode, SQLiteDatabase.CursorFactory factory) {
            return openOrCreateDatabase(name, mode, factory, null);
        }
        @Override public SQLiteDatabase openOrCreateDatabase(
                String name, int mode, SQLiteDatabase.CursorFactory factory,
                DatabaseErrorHandler errorHandler) {
            return SQLiteDatabase.openDatabase(getDatabasePath(name).getAbsolutePath(), factory,
                    SQLiteDatabase.CREATE_IF_NECESSARY, errorHandler);
        }
    }
}
