package wlv.ac.uk.inknote.linkedin;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import wlv.ac.uk.inknote.InkNoteApplication;
import wlv.ac.uk.inknote.model.BlogPost;
import wlv.ac.uk.inknote.services.BlogPostService;
import wlv.ac.uk.inknote.utils.AppExecutors;
import wlv.ac.uk.inknote.utils.ServiceResult;

/** Uses the existing offline blog service. Opening Uploads never contacts LinkedIn. */
public final class LinkedInUploadsViewModel extends AndroidViewModel {
    public static final class State {
        public final boolean choosing, loading, api;
        public final List<BlogPost> posts;
        public final String error;
        State(boolean choosing, boolean loading, boolean api, List<BlogPost> posts, String error) {
            this.choosing = choosing; this.loading = loading; this.api = api;
            this.posts = Collections.unmodifiableList(new ArrayList<>(posts)); this.error = error;
        }
    }
    private final SavedStateHandle saved;
    private final BlogPostService service;
    private final AppExecutors executors;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private List<BlogPost> posts = Collections.emptyList();
    private boolean loading, cleared;
    private String error;
    public LinkedInUploadsViewModel(@NonNull Application application, SavedStateHandle saved) {
        super(application);
        this.saved = saved;
        service = ((InkNoteApplication) application).getContainer().getBlogPostService();
        executors = ((InkNoteApplication) application).getContainer().getExecutors();
        emit();
        if (Boolean.TRUE.equals(saved.get("choose_blog"))) choose(api());
    }
    public LiveData<State> state() { return state; }
    public LiveData<Boolean> advanced() { return saved.getLiveData("advanced_tokens", false); }
    public void toggleAdvanced() {
        saved.set("advanced_tokens", !Boolean.TRUE.equals(advanced().getValue()));
    }
    private boolean api() { return Boolean.TRUE.equals(saved.get("choose_api")); }
    public void choose(boolean api) {
        if (loading) return;
        saved.set("choose_blog", true); saved.set("choose_api", api);
        loading = true; error = null; emit();
        executors.io().execute(() -> {
            ServiceResult<List<BlogPost>> result = service.getLibraryPosts("");
            executors.main().execute(() -> {
                if (cleared) return;
                loading = false;
                if (result.isSuccess()) {
                    posts = new ArrayList<>();
                    for (BlogPost post : result.getData())
                        if (!LinkedInShareContent.blank(LinkedInShareContent.fromBlog(post.getTitle(), post.getBody())))
                            posts.add(post);
                } else error = result.getFailure().getMessage();
                emit();
            });
        });
    }
    public void cancelChoice() { saved.set("choose_blog", false); emit(); }
    private void emit() {
        state.setValue(new State(Boolean.TRUE.equals(saved.get("choose_blog")), loading, api(), posts, error));
    }
    @Override protected void onCleared() { cleared = true; }
}
