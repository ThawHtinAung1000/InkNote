package wlv.ac.uk.inknote.ui.publishing;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.databinding.FragmentPublishingAccountBinding;

/**
 * Connection entry point for the current build, which has no configured LinkedIn OAuth provider.
 * Account identities, tokens, expiry dates and publishing totals must come from an authenticated
 * integration before a connected state can be displayed.
 */
public final class PublishingAccountFragment extends Fragment {
    private FragmentPublishingAccountBinding binding;
    private PublishingAccountViewModel viewModel;
    private AlertDialog details;
    private Snackbar notice;
    private boolean destroyingView;

    @Override public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(PublishingAccountViewModel.class);
    }

    @NonNull @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPublishingAccountBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        destroyingView = false;
        binding.publishingBack.setOnClickListener(clicked -> PublishingNavigation.library(this));
        binding.publishingOfflineAction.setOnClickListener(clicked -> PublishingNavigation.library(this));
        binding.publishingConnect.setOnClickListener(clicked -> viewModel.showDetails());
        binding.publishingHelp.setOnClickListener(clicked -> viewModel.showDetails());
        binding.bottomNavigation.setSelectedItemId(R.id.nav_uploads);
        // MainActivity already owns system-bar, display-cutout and keyboard padding.
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigation, (navigation, insets) -> insets);
        binding.bottomNavigation.setPadding(0, 0, 0, 0);
        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_uploads) return true;
            if (item.getItemId() == R.id.nav_library) PublishingNavigation.library(this);
            else showNotice(getString(R.string.library_settings_pending));
            return false;
        });
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override public void handleOnBackPressed() {
                        PublishingNavigation.library(PublishingAccountFragment.this);
                    }
                });
        wlv.ac.uk.inknote.linkedin.LinkedInFeature.bindAccount(this, binding);
        viewModel.getShowDetails().observe(getViewLifecycleOwner(), show -> {
            if (Boolean.TRUE.equals(show)) showDetails();
            else if (details != null) details.dismiss();
        });
    }

    private void showDetails() {
        if (binding == null || details != null) return;
        details = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.publishing_requirements_title)
                .setMessage(R.string.publishing_requirements_body)
                .setPositiveButton(R.string.publishing_close, (dialog, which) -> viewModel.dismissDetails())
                .setNeutralButton(R.string.publishing_open_requirements, (dialog, which) -> openInformation())
                .create();
        details.setOnDismissListener(dialog -> {
            details = null;
            if (!destroyingView) viewModel.dismissDetails();
        });
        details.show();
    }

    private void openInformation() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(getString(R.string.publishing_requirements_url)))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException failure) {
            showNotice(getString(R.string.publishing_browser_error));
        }
    }

    private void showNotice(String message) {
        if (binding == null) return;
        if (notice != null) notice.dismiss();
        notice = Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG)
                .setAnchorView(binding.bottomNavigation);
        TextView text = notice.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        text.setMaxLines(Integer.MAX_VALUE);
        notice.show();
    }

    @Override public void onDestroyView() {
        destroyingView = true;
        if (details != null) details.dismiss();
        details = null;
        if (notice != null) notice.dismiss();
        notice = null;
        binding = null;
        super.onDestroyView();
    }
}
