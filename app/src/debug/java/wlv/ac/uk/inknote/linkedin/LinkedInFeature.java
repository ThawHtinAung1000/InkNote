package wlv.ac.uk.inknote.linkedin;

import android.view.View;
import androidx.fragment.app.Fragment;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.databinding.FragmentEditorBinding;
import wlv.ac.uk.inknote.databinding.FragmentPublishingAccountBinding;
import wlv.ac.uk.inknote.ui.editor.EditorViewModel;

/** Debug-only entry points. Native sharing is the default; API tools are optional and advanced. */
public final class LinkedInFeature {
    private LinkedInFeature() { }
    public static void bindAccount(Fragment fragment, FragmentPublishingAccountBinding page) {
        new LinkedInUploadsController(fragment, page).bind();
    }
    public static void bindEditor(Fragment fragment, FragmentEditorBinding binding, EditorViewModel model) {
        binding.shareLinkedin.setVisibility(View.VISIBLE);
        boolean[] opening = {false};
        model.getState().observe(fragment.getViewLifecycleOwner(), state ->
                binding.shareLinkedin.setEnabled(!opening[0] && state.postId > 0 && !state.loading && !state.loadFailed
                        && !state.exiting && !state.photoBusy && state.status != EditorViewModel.Status.SAVING));
        binding.shareLinkedin.setOnClickListener(view -> {
            EditorViewModel.State state = model.getState().getValue();
            if (opening[0] || state == null || state.postId <= 0 || state.loading || state.loadFailed
                    || fragment.getParentFragmentManager().isStateSaved()) return;
            opening[0] = true; binding.shareLinkedin.setEnabled(false);
            model.preserveDraft();
            fragment.getParentFragmentManager().beginTransaction().setReorderingAllowed(true)
                    .replace(R.id.fragment_container, LinkedInShareFragment.newInstance(state.title, state.body))
                    .addToBackStack("linkedin_share").commit();
        });
    }
}
