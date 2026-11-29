package wlv.ac.uk.inknote.ui.publishing;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

/** Keeps the connection-information dialog across view and process recreation. */
public final class PublishingAccountViewModel extends ViewModel {
    private static final String SHOW_DETAILS = "publishing_show_details";
    private final SavedStateHandle savedState;

    public PublishingAccountViewModel(SavedStateHandle savedState) {
        this.savedState = savedState;
    }

    public LiveData<Boolean> getShowDetails() {
        return savedState.getLiveData(SHOW_DETAILS, false);
    }

    public void showDetails() {
        savedState.set(SHOW_DETAILS, true);
    }

    public void dismissDetails() {
        savedState.set(SHOW_DETAILS, false);
    }
}
