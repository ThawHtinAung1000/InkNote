package wlv.ac.uk.inknote.linkedin;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;

import wlv.ac.uk.inknote.InkNoteApplication;
import wlv.ac.uk.inknote.utils.AppExecutors;

public final class LinkedInPreviewViewModel extends AndroidViewModel {
    public static final class State {
        public final LinkedInPublisher.Preview preview;
        public final String accountName, accountSub, message;
        public final boolean busy, connected;
        State(LinkedInPublisher.Preview preview, LinkedInSession session, boolean busy, String message) {
            this.preview = preview; this.busy = busy; this.message = message;
            accountName = session == null ? "No connected account" : session.name;
            accountSub = session == null ? "" : session.sub;
            connected = session != null && session.verified && !session.expired(System.currentTimeMillis());
        }
    }
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final LinkedInRuntime runtime;
    private final AppExecutors executors;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinkedInPublisher.Preview preview;
    private LinkedInSession session;
    private boolean busy = true, cleared, refreshing;
    private int operationGeneration;
    private String message;
    private Runnable debounce;
    private final long postId;
    private final String initial, title;

    public LinkedInPreviewViewModel(@NonNull Application application, SavedStateHandle arguments) {
        super(application);
        runtime = LinkedInRuntime.get(application);
        executors = ((InkNoteApplication) application).getContainer().getExecutors();
        Long id = arguments.get("linkedin_post_id"); postId = id == null ? 0 : id;
        String supplied = arguments.get("linkedin_initial"); initial = supplied == null ? "" : supplied;
        String suppliedTitle = arguments.get("linkedin_title"); title = suppliedTitle == null ? "" : suppliedTitle;
        emit();
        refresh();
    }
    public LiveData<State> state() { return state; }
    private void emit() { state.setValue(new State(preview, session, busy, message)); }
    public void refresh() {
        if (refreshing || preview != null && busy) return;
        refreshing = true;
        int requestedGeneration = operationGeneration;
        executors.io().execute(() -> {
            LinkedInPublisher.Preview loaded = null; LinkedInSession account = null; String error = null;
            try {
                loaded = runtime.publisher.load(postId, initial, title);
                account = runtime.publisher.session();
            } catch (LinkedInApi.Failure failure) { error = failure.getMessage(); }
            final LinkedInPublisher.Preview result = loaded; final LinkedInSession connected = account; final String notice = error;
            executors.main().execute(() -> {
                refreshing = false;
                if (cleared || requestedGeneration != operationGeneration) return;
                if (preview == null || !LinkedInPublisher.DRAFT.equals(preview.status)) preview = result;
                session = connected; busy = false;
                if (notice != null) message = notice;
                emit();
                if (result != null && LinkedInPublisher.SENDING.equals(result.status))
                    handler.postDelayed(this::refresh, 1000);
            });
        });
    }
    public void edit(String text, String source, String title, String description) {
        if (busy || preview == null || !LinkedInPublisher.DRAFT.equals(preview.status)) return;
        preview = preview.edited(text, source, title, description);
        if (debounce != null) handler.removeCallbacks(debounce);
        debounce = this::flush;
        handler.postDelayed(debounce, 300);
        emit();
    }
    public void flush() {
        if (debounce != null) handler.removeCallbacks(debounce);
        debounce = null;
        if (preview == null || busy || !LinkedInPublisher.DRAFT.equals(preview.status)) return;
        LinkedInPublisher.Preview snapshot = preview;
        executors.io().execute(() -> {
            try { runtime.publisher.save(snapshot); }
            catch (LinkedInApi.Failure failure) {
                executors.main().execute(() -> { if (!cleared) { message = failure.getMessage(); emit(); } });
            }
        });
    }
    public void publish() {
        if (busy || preview == null || !LinkedInPublisher.DRAFT.equals(preview.status)) return;
        if (session == null || !session.verified || session.expired(System.currentTimeMillis())) {
            message = "Import and validate a replacement token in Publishing account."; emit(); return;
        }
        try { LinkedInApi.checkContent(preview.text, preview.source, preview.title, preview.description); }
        catch (LinkedInApi.Failure failure) { message = failure.getMessage(); emit(); return; }
        flush(); // All previously queued draft writes finish before this attempt starts.
        LinkedInPublisher.Preview snapshot = preview;
        String approvedSub = session.sub;
        operationGeneration++;
        busy = true; message = null; emit();
        executors.io().execute(() -> runtime.worker.execute(() -> {
            LinkedInPublisher.Preview result;
            String notice;
            try {
                result = runtime.publisher.publish(snapshot, approvedSub);
                notice = result.postIdHeader.isEmpty()
                        ? "Published (HTTP 201). LinkedIn did not return x-restli-id; do not repost."
                        : "Published to LinkedIn (HTTP 201).";
            } catch (LinkedInApi.Failure failure) {
                notice = failure.getMessage();
                result = snapshot;
                try { result = runtime.publisher.load(postId, initial, title); } catch (LinkedInApi.Failure ignored) { }
            }
            LinkedInSession account = null;
            try { account = runtime.publisher.session(); } catch (LinkedInApi.Failure ignored) { }
            final LinkedInPublisher.Preview outcome = result; final String status = notice; final LinkedInSession connected = account;
            executors.main().execute(() -> {
                if (!cleared) { preview = outcome; session = connected; busy = false; message = status; emit(); }
            });
        }));
    }
    public void allowAnotherAttempt() {
        if (busy || preview == null) return;
        operationGeneration++;
        busy = true; emit();
        executors.io().execute(() -> {
            String error = null;
            try { runtime.publisher.allowAnotherAttempt(postId); } catch (LinkedInApi.Failure failure) { error = failure.getMessage(); }
            final String notice = error;
            executors.main().execute(() -> {
                if (cleared) return;
                busy = false; message = notice; preview = null; refresh();
            });
        });
    }
    @Override protected void onCleared() {
        cleared = true;
        handler.removeCallbacksAndMessages(null);
        session = null;
    }
}
