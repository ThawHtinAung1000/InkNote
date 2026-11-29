package wlv.ac.uk.inknote.linkedin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.text.DateFormat;
import java.util.Date;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.databinding.FragmentLinkedinPreviewBinding;
import wlv.ac.uk.inknote.ui.publishing.PublishingNavigation;

public final class LinkedInPreviewFragment extends Fragment {
    private FragmentLinkedinPreviewBinding binding;
    private LinkedInPreviewViewModel model;
    private boolean rendering, busy;
    public static LinkedInPreviewFragment newInstance(long id, String title, String body) {
        LinkedInPreviewFragment fragment = new LinkedInPreviewFragment();
        Bundle args = new Bundle();
        args.putLong("linkedin_post_id", id);
        args.putString("linkedin_title", title == null ? "" : title);
        args.putString("linkedin_initial", LinkedInApi.initialText(title, body));
        fragment.setArguments(args);
        return fragment;
    }
    @Override public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        model = new ViewModelProvider(this).get(LinkedInPreviewViewModel.class);
    }
    @NonNull @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentLinkedinPreviewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable value) {
                if (!rendering) model.edit(text(binding.linkedinCommentary), text(binding.linkedinUrl),
                        text(binding.linkedinArticleTitle), text(binding.linkedinDescription));
            }
        };
        binding.linkedinCommentary.addTextChangedListener(watcher);
        binding.linkedinUrl.addTextChangedListener(watcher);
        binding.linkedinArticleTitle.addTextChangedListener(watcher);
        binding.linkedinDescription.addTextChangedListener(watcher);
        binding.linkedinPublish.setOnClickListener(clicked -> model.publish());
        binding.linkedinBack.setOnClickListener(clicked -> back());
        binding.linkedinSettings.setOnClickListener(clicked -> { model.flush(); PublishingNavigation.open(this); });
        binding.linkedinRetry.setOnClickListener(clicked -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.linkedin_retry_title).setMessage(R.string.linkedin_retry_message)
                .setNegativeButton(R.string.library_cancel, null)
                .setPositiveButton(R.string.linkedin_retry_confirm, (dialog, which) -> model.allowAnotherAttempt()).show());
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { back(); }
        });
        model.state().observe(getViewLifecycleOwner(), this::render);
    }
    private void render(LinkedInPreviewViewModel.State state) {
        busy = state.busy;
        binding.linkedinProgress.setVisibility(state.busy ? View.VISIBLE : View.GONE);
        binding.linkedinPreviewAccount.setText(state.accountName + (state.connected ? " • profile validated" : " • connection required"));
        LinkedInPublisher.Preview preview = state.preview;
        boolean draft = preview != null && LinkedInPublisher.DRAFT.equals(preview.status);
        boolean sending = preview != null && LinkedInPublisher.SENDING.equals(preview.status);
        boolean uncertain = preview != null && LinkedInPublisher.UNCERTAIN.equals(preview.status);
        boolean editing = draft && !state.busy;
        rendering = true;
        if (preview != null) {
            setText(binding.linkedinCommentary, preview.text); setText(binding.linkedinUrl, preview.source);
            setText(binding.linkedinArticleTitle, preview.title); setText(binding.linkedinDescription, preview.description);
            binding.linkedinCounter.setText(getString(R.string.linkedin_counter, preview.text.length(), LinkedInApi.budget(preview.text)));
        }
        rendering = false;
        binding.linkedinCommentary.setEnabled(editing); binding.linkedinUrl.setEnabled(editing);
        binding.linkedinArticleTitle.setEnabled(editing); binding.linkedinDescription.setEnabled(editing);
        String validation = null;
        if (preview != null) {
            try { LinkedInApi.checkContent(preview.text, preview.source, preview.title, preview.description); }
            catch (LinkedInApi.Failure failure) { validation = failure.getMessage(); }
        }
        binding.linkedinPublish.setEnabled(editing && state.connected && validation == null);
        binding.linkedinBack.setEnabled(!state.busy && !sending);
        binding.linkedinSettings.setEnabled(!state.busy && !sending);
        binding.linkedinRetry.setVisibility(uncertain ? View.VISIBLE : View.GONE);
        binding.linkedinRetry.setEnabled(!state.busy);
        String message = state.message == null ? "" : state.message;
        if (validation != null && draft) message += "\n" + validation;
        if (sending) message += "\nPublishing is in progress. Do not submit again.";
        if (uncertain) message += "\nOutcome unknown. Check the connected LinkedIn feed before another attempt. No automatic retry.";
        if (preview != null && LinkedInPublisher.PUBLISHED.equals(preview.status))
            message += "\nPublished as " + preview.accountName + " at "
                    + DateFormat.getDateTimeInstance().format(new Date(preview.publishedAt))
                    + "\n" + (preview.postIdHeader.isEmpty() ? "Post ID was not returned." : preview.postIdHeader);
        binding.linkedinResult.setText(message);
    }
    private static String text(EditText input) { return input.getText() == null ? "" : input.getText().toString(); }
    private static void setText(EditText input, String text) {
        if (!text(input).equals(text)) input.setText(text);
    }
    private void back() {
        LinkedInPreviewViewModel.State state = model.state().getValue();
        if (busy || state != null && state.preview != null && LinkedInPublisher.SENDING.equals(state.preview.status)) return;
        model.flush();
        if (!getParentFragmentManager().isStateSaved()) getParentFragmentManager().popBackStack();
    }
    @Override public void onResume() { super.onResume(); model.refresh(); }
    @Override public void onStop() { model.flush(); super.onStop(); }
    @Override public void onDestroyView() { binding = null; super.onDestroyView(); }
}
