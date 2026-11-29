package wlv.ac.uk.inknote.linkedin;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.Date;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.databinding.FragmentPublishingAccountBinding;
import wlv.ac.uk.inknote.databinding.LinkedinAdvancedBinding;
import wlv.ac.uk.inknote.databinding.LinkedinSettingsBinding;
import wlv.ac.uk.inknote.model.BlogPost;
import wlv.ac.uk.inknote.ui.publishing.PublishingNavigation;

/** View-scoped controller for the existing Uploads screen. */
final class LinkedInUploadsController implements DefaultLifecycleObserver {
    private final Fragment source;
    private final FragmentPublishingAccountBinding page;
    private final boolean wasSecure;
    private LinkedInUploadsViewModel model;
    private LinkedinAdvancedBinding advanced;
    private LinkedinSettingsBinding token;
    private AlertDialog picker;
    private boolean navigating, destroying;
    LinkedInUploadsController(Fragment source, FragmentPublishingAccountBinding page) {
        this.source = source; this.page = page;
        wasSecure = (source.requireActivity().getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
    }
    void bind() {
        model = new ViewModelProvider(source).get(LinkedInUploadsViewModel.class);
        source.getViewLifecycleOwner().getLifecycle().addObserver(this);
        page.publishingConnect.setVisibility(View.VISIBLE);
        page.publishingHelp.setVisibility(View.VISIBLE);
        page.publishingConnect.setOnClickListener(view -> model.choose(false));
        ViewGroup parent = (ViewGroup) page.publishingHelp.getParent();
        advanced = LinkedinAdvancedBinding.inflate(LayoutInflater.from(source.requireContext()), parent, false);
        parent.addView(advanced.getRoot(), parent.indexOfChild(page.publishingHelp) + 1);
        advanced.linkedinAdvancedToggle.setOnClickListener(view -> model.toggleAdvanced());
        advanced.linkedinApiPreview.setOnClickListener(view -> model.choose(true));
        model.advanced().observe(source.getViewLifecycleOwner(), showing -> {
            boolean visible = Boolean.TRUE.equals(showing);
            advanced.linkedinAdvancedContent.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible && token == null) {
                token = LinkedinSettingsBinding.inflate(LayoutInflater.from(source.requireContext()), advanced.linkedinTokenContainer, true);
                LinkedInTokenSettings.bind(source, token);
            }
            if (!visible && token != null) token.linkedinToken.setText("");
            if (visible) source.requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            else if (!wasSecure) source.requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        });
        model.state().observe(source.getViewLifecycleOwner(), this::render);
    }
    private void render(LinkedInUploadsViewModel.State state) {
        page.publishingConnect.setEnabled(!state.loading);
        advanced.linkedinApiPreview.setEnabled(!state.loading);
        page.publishingConnect.setText(state.loading ? R.string.linkedin_share_loading : R.string.publishing_connect);
        if (!state.choosing) {
            if (picker != null) picker.dismiss();
            return;
        }
        if (destroying || state.loading || picker != null || !source.isAdded()) return;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(source.requireContext())
                .setTitle(R.string.linkedin_share_choose)
                .setNegativeButton(R.string.library_cancel, (dialog, which) -> model.cancelChoice());
        if (state.error != null) {
            builder.setMessage(state.error).setPositiveButton(R.string.linkedin_share_retry_load,
                    (dialog, which) -> model.choose(state.api));
        } else if (state.posts.isEmpty()) {
            builder.setMessage(R.string.linkedin_share_empty)
                    .setPositiveButton(R.string.publishing_offline_action, (dialog, which) -> {
                        model.cancelChoice(); PublishingNavigation.library(source);
                    });
        } else {
            String[] labels = new String[state.posts.size()];
            for (int i = 0; i < labels.length; i++) {
                BlogPost post = state.posts.get(i);
                String title = LinkedInShareContent.blank(post.getTitle())
                        ? source.getString(R.string.linkedin_share_untitled) : post.getTitle();
                labels[i] = title + "\n" + DateFormat.getDateTimeInstance().format(new Date(post.getUpdatedAt()))
                        + (post.isDraft() ? " • " + source.getString(R.string.linkedin_share_draft) : "");
            }
            builder.setItems(labels, (dialog, which) -> {
                if (navigating || source.getParentFragmentManager().isStateSaved()) return;
                navigating = true;
                BlogPost post = state.posts.get(which);
                model.cancelChoice();
                Fragment preview = state.api ? LinkedInPreviewFragment.newInstance(post.getId(), post.getTitle(), post.getBody())
                        : LinkedInShareFragment.newInstance(post.getTitle(), post.getBody());
                source.getParentFragmentManager().beginTransaction().setReorderingAllowed(true)
                        .replace(R.id.fragment_container, preview).addToBackStack("linkedin_share").commit();
            });
        }
        picker = builder.create();
        picker.setOnCancelListener(dialog -> model.cancelChoice());
        picker.setOnDismissListener(dialog -> {
            picker = null;
            LinkedInUploadsViewModel.State current = model.state().getValue();
            if (!destroying && current != null && current.choosing && !current.loading) render(current);
        });
        picker.show();
    }
    @Override public void onDestroy(@NonNull LifecycleOwner owner) {
        destroying = true;
        if (picker != null) picker.dismiss();
        picker = null;
        if (token != null) token.linkedinToken.setText("");
        if (!wasSecure && source.getActivity() != null)
            source.requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
}
