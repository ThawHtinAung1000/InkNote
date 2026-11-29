package wlv.ac.uk.inknote.ui.publishing;

import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.ui.MainActivity;
import wlv.ac.uk.inknote.ui.library.LibraryContent;
import wlv.ac.uk.inknote.ui.library.LibraryFragment;
import wlv.ac.uk.inknote.ui.library.LibraryViewModel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Exercises native navigation and dialog restoration without altering any messages or preferences. */
@RunWith(AndroidJUnit4.class)
public final class PublishingAccountScreenTest {
    private static final String LIBRARY_TAG = "publishing-library-regression";
    private static final String QUERY = "publishing navigation regression query";

    @Test
    public void sharingHelpRestoresAndBothLibraryRoutesRetainSearchAndFilters() throws InterruptedException {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                FragmentManager manager = activity.getSupportFragmentManager();
                manager.executePendingTransactions();
                manager.beginTransaction()
                        .replace(R.id.fragment_container, new LibraryFragment(), LIBRARY_TAG)
                        .commitNow();
                Fragment library = manager.findFragmentByTag(LIBRARY_TAG);
                assertNotNull(library);
                EditText search = library.requireView().findViewById(R.id.search);
                search.setText(QUERY);
                TabLayout tabs = library.requireView().findViewById(R.id.filter_tabs);
                TabLayout.Tab drafts = tabs.getTabAt(1);
                assertNotNull(drafts);
                drafts.select();
                new ViewModelProvider(library).get(LibraryViewModel.class)
                        .setSort(LibraryContent.Sort.TITLE);

                BottomNavigationView navigation = library.requireView().findViewById(R.id.bottom_navigation);
                navigation.setSelectedItemId(R.id.nav_uploads);
                manager.executePendingTransactions();
                assertPublishingScreen(activity);
                assertEquals(1, manager.getBackStackEntryCount());
            });
            awaitPublishingResumed(scenario);

            scenario.onActivity(activity -> {
                // Click only after the actual screen is resumed, as a user would.
                assertPublishingScreen(activity);
                assertTrue(activity.findViewById(R.id.publishing_help).performClick());
                PublishingAccountViewModel model = publishingModel(activity);
                assertEquals(Boolean.TRUE, model.getShowDetails().getValue());
            });
            awaitRequirementsDialog(scenario);

            scenario.recreate();
            awaitPublishingResumed(scenario);
            awaitRequirementsDialog(scenario);

            AtomicReference<View> dismissedDialog = new AtomicReference<>();
            scenario.onActivity(activity -> {
                assertPublishingScreen(activity);
                View dialog = findRequirementsDialog(activity);
                assertNotNull("Connection requirements should survive rotation.", dialog);
                dismissedDialog.set(dialog);
                TextView close = dialog.findViewById(android.R.id.button1);
                assertNotNull(close);
                assertEquals(activity.getString(R.string.publishing_close), close.getText().toString());
                assertTrue(close.performClick());
            });
            // AlertController dispatches button callbacks through its main-thread Handler.
            awaitRequirementsClosed(scenario, dismissedDialog.get());

            scenario.onActivity(activity -> {
                assertEquals(Boolean.FALSE, publishingModel(activity).getShowDetails().getValue());
                assertNull("Close must remove the actual dialog window.", findRequirementsDialog(activity));

                // Toolbar Back returns to the existing library back-stack entry.
                assertTrue(activity.findViewById(R.id.publishing_back).performClick());
                activity.getSupportFragmentManager().executePendingTransactions();
                assertLibraryState(activity);

                BottomNavigationView libraryNavigation = activity.findViewById(R.id.bottom_navigation);
                libraryNavigation.setSelectedItemId(R.id.nav_uploads);
                activity.getSupportFragmentManager().executePendingTransactions();
                assertPublishingScreen(activity);
                assertNull("A dismissed setup dialog must not reopen on a fresh visit.",
                        findRequirementsDialog(activity));
            });
            awaitPublishingResumed(scenario);

            scenario.onActivity(activity -> {
                // Settings remains pending and must not select a missing destination.
                BottomNavigationView publishingNavigation = activity.findViewById(R.id.bottom_navigation);
                publishingNavigation.setSelectedItemId(R.id.nav_settings);
                assertPublishingScreen(activity);
                assertEquals(R.id.nav_uploads, publishingNavigation.getSelectedItemId());
                assertEquals(1, activity.getSupportFragmentManager().getBackStackEntryCount());

                // The Library tab has the same state-preserving behavior as toolbar Back.
                publishingNavigation.setSelectedItemId(R.id.nav_library);
                activity.getSupportFragmentManager().executePendingTransactions();
                assertLibraryState(activity);
            });
        }
    }

    private static PublishingAccountViewModel publishingModel(MainActivity activity) {
        Fragment current = activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        assertTrue(current instanceof PublishingAccountFragment);
        return new ViewModelProvider(current).get(PublishingAccountViewModel.class);
    }

    private static void assertPublishingScreen(MainActivity activity) {
        Fragment current = activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        assertTrue(current instanceof PublishingAccountFragment);
        BottomNavigationView navigation = current.requireView().findViewById(R.id.bottom_navigation);
        assertEquals(R.id.nav_uploads, navigation.getSelectedItemId());
        TextView setupTitle = current.requireView().findViewById(R.id.publishing_setup_title);
        TextView setupBody = current.requireView().findViewById(R.id.publishing_setup_body);
        assertNotNull(setupTitle);
        assertNotNull(setupBody);
        assertEquals(View.VISIBLE, setupTitle.getVisibility());
        assertEquals(View.VISIBLE, setupBody.getVisibility());
        assertTrue(setupBody.getText().length() > 0);
    }

    private static void assertLibraryState(MainActivity activity) {
        Fragment current = activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        assertTrue(current instanceof LibraryFragment);
        assertEquals(LIBRARY_TAG, current.getTag());
        EditText search = current.requireView().findViewById(R.id.search);
        assertEquals(QUERY, search.getText().toString());
        TabLayout filters = current.requireView().findViewById(R.id.filter_tabs);
        assertEquals(1, filters.getSelectedTabPosition());
        LibraryViewModel model = new ViewModelProvider(current).get(LibraryViewModel.class);
        assertEquals(LibraryContent.Filter.DRAFTS, model.getFilter());
        assertEquals(LibraryContent.Sort.TITLE, model.getSort());
        assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
        BottomNavigationView navigation = current.requireView().findViewById(R.id.bottom_navigation);
        assertEquals(R.id.nav_library, navigation.getSelectedItemId());
    }

    private static void awaitPublishingResumed(ActivityScenario<MainActivity> scenario)
            throws InterruptedException {
        CountDownLatch resumed = new CountDownLatch(1);
        AtomicReference<Lifecycle> lifecycleReference = new AtomicReference<>();
        LifecycleEventObserver observer = (owner, event) -> {
            if (owner.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                resumed.countDown();
            }
        };
        scenario.onActivity(activity -> {
            Fragment current = activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container);
            assertTrue(current instanceof PublishingAccountFragment);
            Lifecycle lifecycle = current.getViewLifecycleOwner().getLifecycle();
            lifecycleReference.set(lifecycle);
            lifecycle.addObserver(observer);
            if (lifecycle.getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) resumed.countDown();
        });
        try {
            assertTrue("Publishing screen did not resume.", resumed.await(10, TimeUnit.SECONDS));
        } finally {
            scenario.onActivity(activity -> lifecycleReference.get().removeObserver(observer));
        }
    }

    private static void awaitRequirementsDialog(ActivityScenario<MainActivity> scenario)
            throws InterruptedException {
        CountDownLatch attached = new CountDownLatch(1);
        AtomicReference<View> root = new AtomicReference<>();
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { attached.countDown(); }
            @Override public void onViewDetachedFromWindow(View view) { }
        };
        scenario.onActivity(activity -> {
            View window = findRequirementsWindow(activity, false);
            assertNotNull("Connect must create the requirements dialog.", window);
            root.set(window);
            window.addOnAttachStateChangeListener(listener);
            if (window.isAttachedToWindow()) attached.countDown();
        });
        try {
            assertTrue("The requirements dialog did not attach.", attached.await(10, TimeUnit.SECONDS));
        } finally {
            scenario.onActivity(activity -> root.get().removeOnAttachStateChangeListener(listener));
        }
    }

    private static void awaitRequirementsClosed(ActivityScenario<MainActivity> scenario, View dialog)
            throws InterruptedException {
        CountDownLatch stateCleared = new CountDownLatch(1);
        CountDownLatch detached = new CountDownLatch(1);
        AtomicReference<LiveData<Boolean>> observed = new AtomicReference<>();
        Observer<Boolean> observer = show -> {
            if (Boolean.FALSE.equals(show)) stateCleared.countDown();
        };
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) { detached.countDown(); }
        };
        scenario.onActivity(activity -> {
            LiveData<Boolean> showDetails = publishingModel(activity).getShowDetails();
            observed.set(showDetails);
            showDetails.observeForever(observer);
            dialog.addOnAttachStateChangeListener(listener);
            if (!dialog.isAttachedToWindow()) detached.countDown();
        });
        try {
            assertTrue("Close did not clear the persisted dialog state.",
                    stateCleared.await(10, TimeUnit.SECONDS));
            assertTrue("Close did not detach the dialog window.", detached.await(10, TimeUnit.SECONDS));
        } finally {
            scenario.onActivity(activity -> {
                observed.get().removeObserver(observer);
                dialog.removeOnAttachStateChangeListener(listener);
            });
        }
    }

    private static View findRequirementsDialog(MainActivity activity) {
        return findRequirementsWindow(activity, true);
    }

    private static View findRequirementsWindow(MainActivity activity, boolean attachedOnly) {
        CharSequence title = activity.getString(R.string.publishing_requirements_title);
        for (View window : WindowInspector.getGlobalWindowViews()) {
            if ((!attachedOnly || window.isAttachedToWindow())
                    && window.findViewById(android.R.id.button1) != null
                    && containsText(window, title)) return window;
        }
        return null;
    }

    private static boolean containsText(View view, CharSequence expected) {
        if (view instanceof TextView && expected.toString().contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                if (containsText(group.getChildAt(index), expected)) return true;
            }
        }
        return false;
    }
}
