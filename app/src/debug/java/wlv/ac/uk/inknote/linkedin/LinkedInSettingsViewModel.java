package wlv.ac.uk.inknote.linkedin;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.time.Instant;

import wlv.ac.uk.inknote.InkNoteApplication;
import wlv.ac.uk.inknote.utils.AppExecutors;

/** Tokens remain in memory only until encrypted; never placed in saved state or LiveData. */
public final class LinkedInSettingsViewModel extends AndroidViewModel {
    public static final class State {
        public final String name, status, expiry, version, message;
        public final boolean busy, hasToken;
        State(LinkedInSession session, boolean busy, String message) {
            this.busy = busy; this.message = message; hasToken = session != null;
            name = session == null || session.name.isEmpty() ? "No connected account" : session.name;
            status = session == null ? "Disconnected" : session.expired(System.currentTimeMillis())
                    ? "Expired — import a replacement token" : session.verified
                    ? "Profile validated • posting permission unverified" : "Not validated — import or validate a token";
            expiry = session == null || session.expiresAt == null ? "" : Instant.ofEpochMilli(session.expiresAt).toString();
            version = session == null ? LinkedInApi.DEFAULT_VERSION : session.version;
        }
    }
    private final LinkedInRuntime runtime;
    private final AppExecutors executors;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private LinkedInSession session;
    private boolean busy = true, cleared;
    public LinkedInSettingsViewModel(@NonNull Application application) {
        super(application);
        runtime = LinkedInRuntime.get(application);
        executors = ((InkNoteApplication) application).getContainer().getExecutors();
        emit(null);
        runtime.worker.execute(() -> {
            LinkedInSession loaded = null; String message = null;
            try { loaded = runtime.publisher.session(); } catch (LinkedInApi.Failure failure) { message = failure.getMessage(); }
            final LinkedInSession result = loaded; final String error = message;
            executors.main().execute(() -> { if (!cleared) { session = result; busy = false; emit(error); } });
        });
    }
    public LiveData<State> state() { return state; }
    private void emit(String message) { state.setValue(new State(session, busy, message)); }
    public void validate(String entered, String expiry, String version) {
        if (busy) return;
        String token = entered.isEmpty() && session != null ? session.token : entered;
        Long expiresAt;
        try { expiresAt = LinkedInApi.parseExpiry(expiry); }
        catch (LinkedInApi.Failure failure) { emit(failure.getMessage()); return; }
        busy = true; emit(null);
        runtime.worker.execute(() -> {
            String message = "Profile validated. Publishing still requires w_member_social.";
            try { runtime.publisher.validate(token, expiresAt, version.trim()); }
            catch (LinkedInApi.Failure failure) { message = failure.getMessage(); }
            LinkedInSession loaded = null;
            try { loaded = runtime.publisher.session(); } catch (LinkedInApi.Failure failure) { message = failure.getMessage(); }
            final LinkedInSession result = loaded; final String notice = message;
            executors.main().execute(() -> { if (!cleared) { session = result; busy = false; emit(notice); } });
        });
    }
    public void remove() {
        if (busy) return;
        busy = true; emit(null);
        runtime.worker.execute(() -> {
            String message = "Connection removed.";
            boolean removed = false;
            try { runtime.publisher.remove(); removed = true; }
            catch (LinkedInApi.Failure failure) { message = failure.getMessage(); }
            final boolean done = removed; final String notice = message;
            executors.main().execute(() -> { if (!cleared) { if (done) session = null; busy = false; emit(notice); } });
        });
    }
    @Override protected void onCleared() { cleared = true; session = null; }
}
