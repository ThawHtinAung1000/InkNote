package wlv.ac.uk.inknote.linkedin;

import android.app.Application;
import android.database.Cursor;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import wlv.ac.uk.inknote.InkNoteApplication;
import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.data.local.InkNoteDbHelper;
import wlv.ac.uk.inknote.model.BlogPost;
import wlv.ac.uk.inknote.services.BlogPostService;
import wlv.ac.uk.inknote.ui.MainActivity;
import wlv.ac.uk.inknote.ui.publishing.PublishingAccountFragment;
import wlv.ac.uk.inknote.utils.AppExecutors;
import wlv.ac.uk.inknote.utils.ServiceResult;

import static org.junit.Assert.*;

/** Exercises the complete local selection/preview flow with a disposable blog. No external launch. */
@RunWith(AndroidJUnit4.class)
public final class LinkedInShareScreenTest {
    @Test public void uploadsSelectsBlogWithoutTokenAndPreservesPreviewAndOriginalOnReturnAndRotation() throws Exception {
        InkNoteApplication application = (InkNoteApplication) InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
        BlogPostService service = application.getContainer().getBlogPostService();
        AppExecutors executors = application.getContainer().getExecutors();
        String title = "LinkedIn share fixture " + UUID.randomUUID();
        String body = "မြန်မာ 😀 \"original\"\n\nOriginal paragraph\nFinal line";
        BlogPost original = executors.io().submit(() -> service.createPost(title, body)).get(10, TimeUnit.SECONDS).getData();
        assertNotNull(original);
        long receiptsBefore = executors.io().submit(() -> publicationCount(application)).get(10, TimeUnit.SECONDS);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            CountDownLatch loaded = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                activity.getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, new PublishingAccountFragment()).commitNow();
                PublishingAccountFragment page = (PublishingAccountFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.fragment_container);
                assertNotNull(page);
                assertNull("No token input in the default flow.", activity.findViewById(R.id.linkedin_token));
                LinkedInUploadsViewModel model = new ViewModelProvider(page).get(LinkedInUploadsViewModel.class);
                model.state().observe(page.getViewLifecycleOwner(), state -> {
                    if (state.choosing && !state.loading) loaded.countDown();
                });
                assertTrue(activity.findViewById(R.id.publishing_connect).performClick());
            });
            assertTrue(loaded.await(10, TimeUnit.SECONDS));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                ListView list = null;
                for (View window : WindowInspector.getGlobalWindowViews()) {
                    ListView candidate = findList(window);
                    if (candidate != null) { list = candidate; break; }
                }
                assertNotNull("Uploads must show a saved-blog picker.", list);
                int selected = -1;
                for (int i = 0; i < list.getAdapter().getCount(); i++)
                    if (list.getAdapter().getItem(i).toString().startsWith(title + "\n")) { selected = i; break; }
                assertTrue("The disposable blog must be available.", selected >= 0);
                assertTrue(list.performItemClick(list.getAdapter().getView(selected, null, list), selected,
                        list.getAdapter().getItemId(selected)));
                activity.getSupportFragmentManager().executePendingTransactions();
                assertTrue(activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container) instanceof LinkedInShareFragment);
                EditText text = activity.findViewById(R.id.linkedin_share_text);
                assertEquals(title + "\n\n" + body, text.getText().toString());
                assertTrue("No access token is required to open LinkedIn.", activity.findViewById(R.id.linkedin_share_open).isEnabled());
                text.setText("မြန်မာ edited 😀\n\n\"Prepared excerpt\"\n@literal #tag");
                ((EditText) activity.findViewById(R.id.linkedin_share_url)).setText("https://example.com/blog");
                LinkedInShareFragment preview = (LinkedInShareFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.fragment_container);
                LinkedInShareViewModel model = new ViewModelProvider(preview).get(LinkedInShareViewModel.class);
                // Simulate a cancelled external handoff; never start a real sharing app.
                assertTrue(model.beginHandoff());
                assertFalse("A second tap must not start another handoff.", model.beginHandoff());
                model.launched(LinkedInShareIntents.Destination.CHOOSER);
                model.paused(); model.resumed();
                assertEquals(LinkedInShareViewModel.Outcome.RETURNED, model.state().getValue().outcome);
                assertEquals(activity.getString(R.string.linkedin_share_returned),
                        ((TextView) activity.findViewById(R.id.linkedin_share_status)).getText().toString());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals("မြန်မာ edited 😀\n\n\"Prepared excerpt\"\n@literal #tag",
                        ((EditText) activity.findViewById(R.id.linkedin_share_text)).getText().toString());
                assertEquals("https://example.com/blog",
                        ((EditText) activity.findViewById(R.id.linkedin_share_url)).getText().toString());
                assertTrue(activity.findViewById(R.id.linkedin_share_open).isEnabled());
            });
            BlogPost retained = executors.io().submit(() -> service.getPostById(original.getId()))
                    .get(10, TimeUnit.SECONDS).getData();
            assertNotNull(retained); assertEquals(title, retained.getTitle()); assertEquals(body, retained.getBody());
            assertEquals(original.getUpdatedAt(), retained.getUpdatedAt());
            assertEquals(receiptsBefore, executors.io().submit(() -> publicationCount(application)).get(10, TimeUnit.SECONDS).longValue());
        } finally {
            assertTrue(executors.io().submit(() -> service.deletePost(original.getId())).get(10, TimeUnit.SECONDS).isSuccess());
        }
    }

    @Test public void editorSharesMaximumLengthBlogAndRotationNeverTruncatesIt() throws Exception {
        InkNoteApplication application = (InkNoteApplication) InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
        BlogPostService service = application.getContainer().getBlogPostService();
        AppExecutors executors = application.getContainer().getExecutors();
        String body = new String(new char[100000]).replace('\0', 'w');
        String title = "Long share " + UUID.randomUUID();
        BlogPost original = executors.io().submit(() -> service.createPost(title, body)).get(10, TimeUnit.SECONDS).getData();
        assertNotNull(original);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            CountDownLatch ready = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                wlv.ac.uk.inknote.ui.editor.EditorFragment editor =
                        wlv.ac.uk.inknote.ui.editor.EditorFragment.newInstance(original.getId());
                activity.getSupportFragmentManager().beginTransaction().replace(R.id.fragment_container, editor).commitNow();
                new ViewModelProvider(editor).get(wlv.ac.uk.inknote.ui.editor.EditorViewModel.class)
                        .getState().observe(editor.getViewLifecycleOwner(), state -> {
                            if (!state.loading && !state.loadFailed && state.postId == original.getId()) ready.countDown();
                        });
            });
            assertTrue(ready.await(15, TimeUnit.SECONDS));
            scenario.onActivity(activity -> {
                assertTrue(activity.findViewById(R.id.share_linkedin).performClick());
                activity.getSupportFragmentManager().executePendingTransactions();
                assertTrue(activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container) instanceof LinkedInShareFragment);
                assertEquals(title + "\n\n" + body, ((EditText) activity.findViewById(R.id.linkedin_share_text)).getText().toString());
                assertFalse("Long blogs need an excerpt before handoff.", activity.findViewById(R.id.linkedin_share_open).isEnabled());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                EditText preview = activity.findViewById(R.id.linkedin_share_text);
                assertEquals(title + "\n\n" + body, preview.getText().toString());
                preview.setText("An approved short excerpt");
                assertTrue(activity.findViewById(R.id.linkedin_share_open).isEnabled());
            });
            assertEquals(body, executors.io().submit(() -> service.getPostById(original.getId()))
                    .get(10, TimeUnit.SECONDS).getData().getBody());
        } finally {
            assertTrue(executors.io().submit(() -> service.deletePost(original.getId())).get(10, TimeUnit.SECONDS).isSuccess());
        }
    }

    @Test public void recreatedHandoffKeepsTextAndDoesNotAutomaticallyReopenLinkedIn() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Map<String, Object> saved = new HashMap<>();
            saved.put("share_text", "မြန်မာ\n\nPrepared 😀");
            saved.put("share_url", "https://example.com");
            saved.put("share_opening", true);
            saved.put("share_handed_off", true);
            LinkedInShareViewModel model = new LinkedInShareViewModel(new SavedStateHandle(saved));
            assertFalse(model.state().getValue().opening);
            assertEquals(LinkedInShareViewModel.Outcome.RETURNED, model.state().getValue().outcome);
            assertEquals("မြန်မာ\n\nPrepared 😀\n\nhttps://example.com", model.payload());
        });
    }
    @Test public void unavailableTargetAndOversizedContentKeepTheEditableDraft() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            LinkedInShareViewModel model = new LinkedInShareViewModel(new SavedStateHandle());
            model.edit("မြန်မာ\n\nDraft 😀", "");
            assertTrue(model.beginHandoff());
            model.launched(LinkedInShareIntents.Destination.UNAVAILABLE);
            assertFalse(model.state().getValue().opening);
            assertEquals("မြန်မာ\n\nDraft 😀", model.payload());
            assertEquals(LinkedInShareViewModel.Outcome.UNAVAILABLE, model.state().getValue().outcome);
            String oversized = new String(new char[3001]).replace('\0', 'က');
            model.edit(oversized, "");
            assertFalse(model.beginHandoff());
            assertEquals(oversized, model.state().getValue().text);
            model.edit("Prepared excerpt", "");
            assertTrue(model.beginHandoff());
        });
    }
    private static ListView findList(View view) {
        if (view instanceof ListView) return (ListView) view;
        if (view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view;
            for (int i = 0; i < parent.getChildCount(); i++) {
                ListView found = findList(parent.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
    private static long publicationCount(Application application) {
        try (InkNoteDbHelper helper = new InkNoteDbHelper(application);
             Cursor cursor = helper.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM linkedin_publications", null)) {
            assertTrue(cursor.moveToFirst()); return cursor.getLong(0);
        }
    }
}
