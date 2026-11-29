package wlv.ac.uk.inknote.ui.editor;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;

import java.io.IOException;

import wlv.ac.uk.inknote.InkNoteApplication;
import wlv.ac.uk.inknote.utils.AppExecutors;
import wlv.ac.uk.inknote.utils.AppLogger;
import wlv.ac.uk.inknote.utils.CameraCaptureFiles;

/** Owns a camera destination until the editor has imported or cancelled it. */
public final class CameraCaptureViewModel extends AndroidViewModel {
    private enum Phase { IDLE, PREPARING, READY, LAUNCHED, CAPTURED, IMPORTING }

    public static final class State {
        public final boolean preparing, busy, importing, error;
        public final Uri launchUri, capturedUri;

        private State(CameraCaptureViewModel model) {
            preparing = model.phase == Phase.PREPARING;
            busy = model.phase != Phase.IDLE;
            importing = model.phase == Phase.IMPORTING;
            error = model.error;
            launchUri = model.phase == Phase.READY ? model.destination : null;
            capturedUri = model.phase == Phase.CAPTURED ? model.destination : null;
        }
    }

    private final SavedStateHandle savedState;
    private final AppExecutors executors;
    private final CameraCaptureFiles files;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private Uri destination;
    private Phase phase = Phase.IDLE;
    private boolean error, cleared;

    public CameraCaptureViewModel(@NonNull Application application, SavedStateHandle savedState) {
        this(application, savedState,
                ((InkNoteApplication) application).getContainer().getExecutors(),
                new CameraCaptureFiles(application));
    }

    CameraCaptureViewModel(@NonNull Application application, SavedStateHandle savedState,
                           AppExecutors executors, CameraCaptureFiles files) {
        super(application);
        this.savedState = savedState;
        this.executors = executors;
        this.files = files;
        String restoredUri = savedState.get("camera_destination");
        String restoredPhase = savedState.get("camera_phase");
        if (restoredUri != null) {
            try {
                phase = restoredPhase == null ? Phase.IDLE : Phase.valueOf(restoredPhase);
                if (phase != Phase.IDLE && phase != Phase.PREPARING) {
                    destination = Uri.parse(restoredUri);
                } else phase = Phase.IDLE;
            } catch (IllegalArgumentException ignored) {
                phase = Phase.IDLE;
            }
        }
        publish();
    }

    public LiveData<State> getState() { return state; }

    public void prepare() {
        if (cleared || phase != Phase.IDLE) return;
        phase = Phase.PREPARING;
        error = false;
        publish();
        executors.io().execute(() -> {
            Uri created = null;
            try { created = files.create(); }
            catch (IOException | SecurityException failure) {
                AppLogger.failure(AppLogger.Operation.IMPORT_PHOTO, failure);
            }
            Uri result = created;
            executors.main().execute(() -> {
                if (cleared) {
                    cleanup(result);
                    return;
                }
                if (result == null) {
                    phase = Phase.IDLE;
                    error = true;
                } else {
                    destination = result;
                    phase = Phase.READY;
                }
                publish();
            });
        });
    }

    /** Consumes the launch before leaving the app so rotation cannot launch twice. */
    public Uri consumeLaunch() {
        if (phase != Phase.READY) return null;
        Uri uri = destination;
        phase = Phase.LAUNCHED;
        publish();
        return uri;
    }

    public Uri onCaptureResult(boolean captured) {
        if (phase != Phase.LAUNCHED || destination == null) return null;
        if (!captured) {
            release();
            return null;
        }
        phase = Phase.CAPTURED;
        publish();
        return destination;
    }

    /** Wait until the editor is loaded before handing over the restored result. */
    public Uri consumeCapturedPhoto() {
        if (phase != Phase.CAPTURED) return null;
        Uri uri = destination;
        phase = Phase.IMPORTING;
        publish();
        return uri;
    }

    public void onLaunchFailed() {
        release();
        error = true;
        publish();
    }

    /** Call after editor pendingPhoto/photoBusy are both false, including cancellation. */
    public void onImportFinished() {
        if (phase == Phase.IMPORTING) release();
    }

    public void clearError() {
        if (!error) return;
        error = false;
        publish();
    }

    private void release() {
        Uri uri = destination;
        destination = null;
        phase = Phase.IDLE;
        publish();
        cleanup(uri);
    }

    private void publish() {
        savedState.set("camera_destination", destination == null ? null : destination.toString());
        savedState.set("camera_phase", phase.name());
        state.setValue(new State(this));
    }

    private void cleanup(Uri uri) {
        if (uri == null) return;
        // The same serial executor runs editor imports, so cleanup follows any active copy.
        executors.io().execute(() -> {
            try { files.delete(uri); }
            catch (IOException | SecurityException failure) { AppLogger.cleanupPending(); }
        });
    }

    @Override protected void onCleared() {
        cleared = true;
        cleanup(destination);
        super.onCleared();
    }
}
