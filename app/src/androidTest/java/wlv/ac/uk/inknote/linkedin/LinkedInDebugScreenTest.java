package wlv.ac.uk.inknote.linkedin;

import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import wlv.ac.uk.inknote.R;
import wlv.ac.uk.inknote.ui.MainActivity;
import wlv.ac.uk.inknote.ui.publishing.PublishingAccountFragment;
import static org.junit.Assert.*;

/** Only imports text into the UI: never validates a token or sends a network request. */
@RunWith(AndroidJUnit4.class)
public final class LinkedInDebugScreenTest {
    @Test public void tokenIsMaskedSecureAndNotRestoredAfterRotation() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                activity.getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, new PublishingAccountFragment()).commitNow();
                assertNull("Default sharing must not request an access token.", activity.findViewById(R.id.linkedin_token));
                assertTrue(activity.findViewById(R.id.publishing_connect).isShown());
                assertTrue(activity.findViewById(R.id.linkedin_advanced_toggle).performClick());
            });
            CountDownLatch ready = new CountDownLatch(1);
            scenario.onActivity(activity -> {
                PublishingAccountFragment fragment = (PublishingAccountFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.fragment_container);
                LinkedInSettingsViewModel model = new ViewModelProvider(fragment).get(LinkedInSettingsViewModel.class);
                model.state().observe(fragment.getViewLifecycleOwner(), state -> { if (!state.busy) ready.countDown(); });
            });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            scenario.onActivity(activity -> {
                EditText token = activity.findViewById(R.id.linkedin_token);
                assertNotNull(token);
                assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, token.getInputType() & InputType.TYPE_MASK_VARIATION);
                assertFalse(token.isSaveEnabled());
                assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, token.getImportantForAutofill());
                assertTrue((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
                token.setText("mock-unsubmitted-token");
                assertNotNull(activity.findViewById(R.id.linkedin_validate));
                assertNotNull(activity.findViewById(R.id.linkedin_remove));
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                EditText token = activity.findViewById(R.id.linkedin_token);
                assertNotNull(token);
                assertEquals("", token.getText().toString());
            });
        }
    }
}
