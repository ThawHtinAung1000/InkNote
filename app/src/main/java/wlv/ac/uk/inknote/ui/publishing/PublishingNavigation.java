package wlv.ac.uk.inknote.ui.publishing;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.ui.library.LibraryFragment;

/** Opens only implemented screens and retains the library's query, filter and scroll state. */
public final class PublishingNavigation {
    private static final String BACK_STACK_NAME = "publishing_account";

    private PublishingNavigation() { }

    public static void open(Fragment source) {
        FragmentManager manager = source.getParentFragmentManager();
        if (manager.isStateSaved() || manager.isDestroyed()
                || manager.findFragmentById(R.id.fragment_container) instanceof PublishingAccountFragment) return;
        manager.beginTransaction().setReorderingAllowed(true)
                .replace(R.id.fragment_container, PublishingAccountFragment.class, null)
                .addToBackStack(BACK_STACK_NAME)
                .commit();
    }

    public static void library(Fragment source) {
        FragmentManager manager = source.getParentFragmentManager();
        if (manager.isStateSaved() || manager.isDestroyed()) return;
        for (int index = manager.getBackStackEntryCount() - 1; index >= 0; index--) {
            if (BACK_STACK_NAME.equals(manager.getBackStackEntryAt(index).getName())) {
                manager.popBackStack(BACK_STACK_NAME, FragmentManager.POP_BACK_STACK_INCLUSIVE);
                return;
            }
        }
        manager.beginTransaction().setReorderingAllowed(true)
                .replace(R.id.fragment_container, LibraryFragment.class, null)
                .commit();
    }
}
