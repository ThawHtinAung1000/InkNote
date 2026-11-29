package wlv.ac.uk.inknote.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Temporary camera originals; retained attachments are owned by AttachmentFiles. */
public final class CameraCaptureFiles {
    private static final String DIRECTORY = "camera_capture";
    private final Context context;

    public CameraCaptureFiles(Context context) {
        this.context = context.getApplicationContext();
    }

    public Uri create() throws IOException {
        AppExecutors.requireWorkerThread();
        File directory = directory();
        if (!directory.isDirectory() && !directory.mkdir()) {
            throw new IOException("Camera photo storage is unavailable.");
        }
        File destination = File.createTempFile("capture-", ".jpg", directory);
        try {
            return FileProvider.getUriForFile(context, authority(), destination);
        } catch (RuntimeException failure) {
            if (!destination.delete() && destination.exists()) AppLogger.cleanupPending();
            throw new IOException("Camera photo storage is unavailable.", failure);
        }
    }

    /** Rejects any URI outside our narrow capture directory, including traversal. */
    public void delete(Uri uri) throws IOException {
        AppExecutors.requireWorkerThread();
        if (uri == null || !"content".equals(uri.getScheme())
                || !authority().equals(uri.getAuthority())
                || uri.getQuery() != null || uri.getFragment() != null) return;
        List<String> segments = uri.getPathSegments();
        if (segments.size() != 2 || !DIRECTORY.equals(segments.get(0))) return;
        String name = segments.get(1);
        if (!name.startsWith("capture-") || !name.endsWith(".jpg")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) return;
        File directory = directory();
        File file = new File(directory, name).getCanonicalFile();
        if (!directory.equals(file.getParentFile()) || file.isDirectory()) return;
        context.revokeUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (file.exists() && !file.delete()) {
            throw new IOException("The temporary camera photo could not be removed.");
        }
    }

    private String authority() {
        return context.getPackageName() + ".camera";
    }

    private File directory() throws IOException {
        File root = context.getCacheDir().getCanonicalFile();
        File directory = new File(root, DIRECTORY).getCanonicalFile();
        if (!root.equals(directory.getParentFile())
                || (directory.exists() && !directory.isDirectory())) {
            throw new IOException("Camera photo storage is unavailable.");
        }
        return directory;
    }
}
