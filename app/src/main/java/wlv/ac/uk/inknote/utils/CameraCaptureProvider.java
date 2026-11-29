package wlv.ac.uk.inknote.utils;

import androidx.core.content.FileProvider;

/** Exposes only the temporary camera output directory configured in the manifest. */
public final class CameraCaptureProvider extends FileProvider {
    public CameraCaptureProvider() {
        super();
    }
}
