package wlv.ac.uk.inknote.linkedin;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

/** Keeps the prepared text across cancellation, rotation and process recreation. No API calls. */
public final class LinkedInShareViewModel extends ViewModel {
    public enum Outcome { READY, OPENING, LINKEDIN, CHOOSER, WEBSITE, RETURNED, UNAVAILABLE, COPIED, COPY_FAILED }
    public static final class State {
        public final String text, url;
        public final Outcome outcome;
        public final boolean opening;
        public final LinkedInShareContent.Problem problem;
        State(String text, String url, Outcome outcome, boolean opening) {
            this.text = text; this.url = url; this.outcome = outcome; this.opening = opening;
            problem = LinkedInShareContent.validate(text, url);
        }
    }
    private final SavedStateHandle saved;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private String text, url;
    private Outcome outcome = Outcome.READY;
    private boolean opening, leftApp;

    public LinkedInShareViewModel(SavedStateHandle saved) {
        this.saved = saved;
        String existing = saved.get("share_text");
        // Consume the seed so saved state does not duplicate a maximum-length local blog.
        String initial = saved.remove("share_initial");
        text = existing != null ? existing : initial == null ? "" : initial;
        String restoredUrl = saved.get("share_url");
        url = restoredUrl == null ? "" : restoredUrl;
        // Recreated sessions never reopen LinkedIn automatically, even if interrupted mid-handoff.
        if (Boolean.TRUE.equals(saved.get("share_opening"))
                || Boolean.TRUE.equals(saved.get("share_handed_off"))) outcome = Outcome.RETURNED;
        persist(); emit();
    }
    public LiveData<State> state() { return state; }
    public void edit(String text, String url) {
        if (opening) return;
        this.text = text; this.url = url;
        persist(); emit();
    }
    public boolean beginHandoff() {
        if (opening || LinkedInShareContent.validate(text, url) != LinkedInShareContent.Problem.NONE) return false;
        opening = true; leftApp = false; outcome = Outcome.OPENING;
        persist(); emit(); return true;
    }
    public String payload() { return LinkedInShareContent.compose(text, url); }
    public void launched(LinkedInShareIntents.Destination destination) {
        if (destination == LinkedInShareIntents.Destination.UNAVAILABLE) {
            opening = false; outcome = Outcome.UNAVAILABLE;
        } else {
            outcome = destination == LinkedInShareIntents.Destination.LINKEDIN ? Outcome.LINKEDIN : Outcome.CHOOSER;
            saved.set("share_handed_off", true);
        }
        persist(); emit();
    }
    public void websiteOpened(boolean success) {
        outcome = success ? Outcome.WEBSITE : Outcome.UNAVAILABLE;
        opening = success; leftApp = false;
        if (success) saved.set("share_handed_off", true);
        persist(); emit();
    }
    public void copied(boolean success) {
        outcome = success ? Outcome.COPIED : Outcome.COPY_FAILED;
        emit();
    }
    public void paused() { if (opening) leftApp = true; }
    public void resumed() {
        if (opening && leftApp) {
            opening = false; leftApp = false; outcome = Outcome.RETURNED;
            persist(); emit();
        }
    }
    private void persist() {
        saved.set("share_text", text); saved.set("share_url", url); saved.set("share_opening", opening);
    }
    private void emit() { state.setValue(new State(text, url, outcome, opening)); }
}
