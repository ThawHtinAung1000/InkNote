package wlv.ac.uk.inknote.linkedin;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.databinding.FragmentLinkedinShareBinding;

/** Hands approved plain text to another app; it never calls the LinkedIn Posts API. */
public final class LinkedInShareFragment extends Fragment {
    private FragmentLinkedinShareBinding binding;
    private LinkedInShareViewModel model;
    private boolean rendering;

    public static LinkedInShareFragment newInstance(String title, String body) {
        LinkedInShareFragment fragment = new LinkedInShareFragment();
        Bundle arguments = new Bundle();
        arguments.putString("share_initial", LinkedInShareContent.fromBlog(title, body));
        fragment.setArguments(arguments);
        return fragment;
    }
    @Override public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        model = new ViewModelProvider(this).get(LinkedInShareViewModel.class);
    }
    @NonNull @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentLinkedinShareBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable value) {
                if (!rendering) model.edit(text(binding.linkedinShareText), text(binding.linkedinShareUrl));
            }
        };
        binding.linkedinShareText.addTextChangedListener(watcher);
        binding.linkedinShareUrl.addTextChangedListener(watcher);
        binding.linkedinShareBack.setOnClickListener(clicked -> {
            if (!getParentFragmentManager().isStateSaved()) getParentFragmentManager().popBackStack();
        });
        binding.linkedinShareOpen.setOnClickListener(clicked -> {
            if (model.beginHandoff())
                model.launched(LinkedInShareIntents.open(this::startActivity, model.payload(), getString(R.string.linkedin_share_chooser)));
        });
        binding.linkedinShareOther.setOnClickListener(clicked -> {
            if (model.beginHandoff())
                model.launched(LinkedInShareIntents.chooser(this::startActivity, model.payload(), getString(R.string.linkedin_share_chooser)));
        });
        binding.linkedinShareCopy.setOnClickListener(clicked -> {
            try {
                ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard == null) { model.copied(false); return; }
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.linkedin_share_preview), model.payload()));
                model.copied(true);
            } catch (SecurityException failure) { model.copied(false); }
        });
        binding.linkedinShareWebsite.setOnClickListener(clicked -> {
            if (!model.beginHandoff()) return;
            try {
                startActivity(LinkedInShareIntents.websiteIntent());
                model.websiteOpened(true);
            } catch (ActivityNotFoundException | SecurityException unavailable) { model.websiteOpened(false); }
        });
        model.state().observe(getViewLifecycleOwner(), this::render);
    }
    private void render(LinkedInShareViewModel.State state) {
        rendering = true;
        setText(binding.linkedinShareText, state.text);
        setText(binding.linkedinShareUrl, state.url);
        rendering = false;
        binding.linkedinShareText.setEnabled(!state.opening);
        binding.linkedinShareUrl.setEnabled(!state.opening);
        binding.linkedinShareCounter.setText(getString(R.string.linkedin_share_count, model.payload().length()));
        int error = switch (state.problem) {
            case EMPTY -> R.string.linkedin_share_text_required;
            case TOO_LONG -> R.string.linkedin_share_too_long;
            case INVALID_URL -> R.string.linkedin_share_invalid_url;
            case INVALID_UNICODE -> R.string.linkedin_share_invalid_unicode;
            case NONE -> 0;
        };
        binding.linkedinShareError.setText(error == 0 ? "" : getString(error));
        boolean enabled = !state.opening && state.problem == LinkedInShareContent.Problem.NONE;
        binding.linkedinShareOpen.setEnabled(enabled); binding.linkedinShareOther.setEnabled(enabled);
        binding.linkedinShareCopy.setEnabled(enabled); binding.linkedinShareWebsite.setEnabled(enabled);
        int notice = switch (state.outcome) {
            case READY -> R.string.linkedin_share_ready;
            case OPENING -> R.string.linkedin_share_opening;
            case LINKEDIN -> R.string.linkedin_share_sent;
            case CHOOSER -> R.string.linkedin_share_fallback;
            case WEBSITE -> R.string.linkedin_share_website_notice;
            case RETURNED -> R.string.linkedin_share_returned;
            case UNAVAILABLE -> R.string.linkedin_share_unavailable;
            case COPIED -> R.string.linkedin_share_copied;
            case COPY_FAILED -> R.string.linkedin_share_copy_failed;
        };
        binding.linkedinShareStatus.setText(notice);
    }
    private static String text(EditText input) { return input.getText() == null ? "" : input.getText().toString(); }
    private static void setText(EditText input, String text) {
        if (!text(input).equals(text)) input.setText(text);
    }
    @Override public void onPause() { model.paused(); super.onPause(); }
    @Override public void onResume() { super.onResume(); model.resumed(); }
    @Override public void onDestroyView() { binding = null; super.onDestroyView(); }
}
