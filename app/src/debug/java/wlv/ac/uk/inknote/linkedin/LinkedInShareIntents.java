package wlv.ac.uk.inknote.linkedin;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;

/** Launching a share target never establishes an account connection or proves publication. */
public final class LinkedInShareIntents {
    public static final String LINKEDIN_PACKAGE = "com.linkedin.android";
    public enum Destination { LINKEDIN, CHOOSER, UNAVAILABLE }
    public interface Launcher { void launch(Intent intent); }
    private LinkedInShareIntents() { }

    public static Intent textIntent(String text) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
    }
    public static Intent websiteIntent() {
        // No private blog text, token, or credentials go into a URL.
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.linkedin.com/feed/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
    }
    public static Destination open(Launcher launcher, String text, String chooserTitle) {
        try {
            launcher.launch(textIntent(text).setPackage(LINKEDIN_PACKAGE));
            return Destination.LINKEDIN;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return chooser(launcher, text, chooserTitle);
        }
    }
    public static Destination chooser(Launcher launcher, String text, String title) {
        try {
            launcher.launch(Intent.createChooser(textIntent(text), title));
            return Destination.CHOOSER;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return Destination.UNAVAILABLE;
        }
    }
}
