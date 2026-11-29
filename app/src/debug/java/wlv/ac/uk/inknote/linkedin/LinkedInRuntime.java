package wlv.ac.uk.inknote.linkedin;

import android.app.Application;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import wlv.ac.uk.inknote.data.local.InkNoteDbHelper;

/** Application-scoped connection and submission gate. Slow networking never blocks offline saves. */
public final class LinkedInRuntime {
    private static LinkedInRuntime instance;
    public final LinkedInPublisher publisher;
    public final ExecutorService worker = Executors.newFixedThreadPool(2,
            task -> new Thread(task, "inknote-linkedin"));
    private LinkedInRuntime(Application application) {
        publisher = new LinkedInPublisher(new LinkedInApi(new LinkedInApi.UrlConnectionTransport()),
                new LinkedInStore(application, new InkNoteDbHelper(application)));
    }
    public static synchronized LinkedInRuntime get(Application application) {
        if (instance == null) instance = new LinkedInRuntime(application);
        return instance;
    }
}
