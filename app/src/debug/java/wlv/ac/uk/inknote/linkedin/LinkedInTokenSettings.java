package wlv.ac.uk.inknote.linkedin;

import android.widget.EditText;
import android.view.View;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import wlv.ac.uk.inknote.databinding.LinkedinSettingsBinding;

/** Optional advanced API tools. The normal sharing flow never constructs this binding or model. */
final class LinkedInTokenSettings {
    private LinkedInTokenSettings() { }
    private static String text(EditText field) { return field.getText() == null ? "" : field.getText().toString(); }
    static void bind(Fragment fragment, LinkedinSettingsBinding binding) {
        LinkedInSettingsViewModel model = new ViewModelProvider(fragment).get(LinkedInSettingsViewModel.class);
        binding.linkedinValidate.setOnClickListener(view -> {
            String token = text(binding.linkedinToken);
            binding.linkedinToken.setText("");
            model.validate(token, text(binding.linkedinExpiry), text(binding.linkedinVersion));
        });
        binding.linkedinRemove.setOnClickListener(view -> {
            binding.linkedinToken.setText("");
            model.remove();
        });
        final boolean[] populated = {false};
        model.state().observe(fragment.getViewLifecycleOwner(), state -> {
            binding.linkedinAccount.setText(state.name);
            binding.linkedinStatus.setText(state.status);
            binding.linkedinExpiryStatus.setText(state.expiry.isEmpty() ? "Expiry unknown" : "Expiry: " + state.expiry);
            binding.linkedinNotice.setText(state.message == null ? "" : state.message);
            binding.linkedinWorking.setVisibility(state.busy ? View.VISIBLE : View.GONE);
            binding.linkedinValidate.setEnabled(!state.busy); binding.linkedinRemove.setEnabled(!state.busy);
            binding.linkedinToken.setEnabled(!state.busy); binding.linkedinExpiry.setEnabled(!state.busy);
            binding.linkedinVersion.setEnabled(!state.busy);
            if (!populated[0] && !state.busy) {
                populated[0] = true;
                binding.linkedinExpiry.setText(state.expiry); binding.linkedinVersion.setText(state.version);
            }
        });
    }
}
