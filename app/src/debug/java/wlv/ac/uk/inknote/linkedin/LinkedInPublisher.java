package wlv.ac.uk.inknote.linkedin;

import java.util.concurrent.atomic.AtomicBoolean;

/** No automatic retries. The durable SENDING marker covers process death and lost responses. */
public final class LinkedInPublisher {
    public static final String DRAFT = "DRAFT", SENDING = "SENDING", UNCERTAIN = "UNCERTAIN", PUBLISHED = "PUBLISHED";
    public static final class Preview {
        public final long postId;
        public final String text, source, title, description, status, postIdHeader, accountName;
        public final long publishedAt;
        public Preview(long postId, String text, String source, String title, String description,
                       String status, String postIdHeader, String accountName, long publishedAt) {
            this.postId = postId; this.text = text; this.source = source; this.title = title;
            this.description = description; this.status = status; this.postIdHeader = postIdHeader;
            this.accountName = accountName; this.publishedAt = publishedAt;
        }
        public Preview edited(String text, String source, String title, String description) {
            return new Preview(postId, text, source, title, description, status, postIdHeader, accountName, publishedAt);
        }
    }
    public interface Store {
        LinkedInSession session() throws Exception;
        void saveSession(LinkedInSession session) throws Exception;
        void removeSession() throws Exception;
        Preview preview(long postId) throws Exception;
        void savePreview(Preview preview) throws Exception;
        boolean begin(Preview preview) throws Exception;
        void mark(long postId, String state) throws Exception;
        void complete(Preview preview, LinkedInSession account, String id, long at) throws Exception;
    }
    private final LinkedInApi api;
    private final Store store;
    private final AtomicBoolean active = new AtomicBoolean();

    public LinkedInPublisher(LinkedInApi api, Store store) { this.api = api; this.store = store; }
    public boolean isActive() { return active.get(); }
    private void enter() throws LinkedInApi.Failure {
        if (!active.compareAndSet(false, true)) throw new LinkedInApi.Failure(LinkedInApi.Kind.BUSY, "A LinkedIn operation is already running.");
    }
    private static LinkedInApi.Failure storage() {
        return new LinkedInApi.Failure(LinkedInApi.Kind.STORAGE, "Secure local storage is unavailable. Remove the connection and import your token again if necessary.");
    }
    public LinkedInSession session() throws LinkedInApi.Failure {
        try { return store.session(); } catch (Exception failure) { throw storage(); }
    }
    public LinkedInSession validate(String token, Long expiresAt, String version) throws LinkedInApi.Failure {
        enter();
        try {
            if (expiresAt != null && expiresAt <= System.currentTimeMillis())
                throw new LinkedInApi.Failure(LinkedInApi.Kind.AUTH, "This expiry date has passed. Import a replacement access token.");
            if (!version.matches("[0-9]{4}(0[1-9]|1[0-2])"))
                throw new LinkedInApi.Failure(LinkedInApi.Kind.INPUT, "LinkedIn-Version must use YYYYMM format.");
            // Persist the replacement as unverified first: an old account must never remain connected.
            store.saveSession(new LinkedInSession(token, expiresAt, version, "", "", false));
            LinkedInApi.Account account = api.validate(token);
            LinkedInSession connected = new LinkedInSession(token, expiresAt, version, account.sub, account.name, true);
            store.saveSession(connected);
            return connected;
        } catch (LinkedInApi.Failure failure) { throw failure; }
        catch (Exception failure) { throw storage(); }
        finally { active.set(false); }
    }
    public void remove() throws LinkedInApi.Failure {
        enter();
        try { store.removeSession(); } catch (Exception failure) { throw storage(); }
        finally { active.set(false); }
    }
    public Preview load(long id, String initialText, String title) throws LinkedInApi.Failure {
        try {
            Preview preview = store.preview(id);
            if (preview == null) {
                preview = new Preview(id, initialText, "", title, "", DRAFT, "", "", 0);
                store.savePreview(preview);
            } else if (SENDING.equals(preview.status) && !active.get()) {
                store.mark(id, UNCERTAIN);
                preview = store.preview(id);
            }
            return preview;
        } catch (Exception failure) { throw storage(); }
    }
    public void save(Preview preview) throws LinkedInApi.Failure {
        try { store.savePreview(preview); } catch (Exception failure) { throw storage(); }
    }
    /** Only called after the user explicitly acknowledges checking their LinkedIn feed. */
    public void allowAnotherAttempt(long id) throws LinkedInApi.Failure {
        if (active.get()) throw new LinkedInApi.Failure(LinkedInApi.Kind.BUSY, "Wait for LinkedIn to finish.");
        try {
            Preview preview = store.preview(id);
            if (preview != null && UNCERTAIN.equals(preview.status)) store.mark(id, DRAFT);
        } catch (Exception failure) { throw storage(); }
    }

    public Preview publish(Preview preview, String approvedSub) throws LinkedInApi.Failure {
        enter();
        boolean started = false, confirmed = false;
        try {
            LinkedInSession session = store.session();
            if (session == null || !session.verified || session.expired(System.currentTimeMillis()))
                throw new LinkedInApi.Failure(LinkedInApi.Kind.AUTH, "Import and validate a current Postman token in Publishing account.");
            if (!session.sub.equals(approvedSub))
                throw new LinkedInApi.Failure(LinkedInApi.Kind.INPUT, "The connected account changed. Reopen the preview and review the account before publishing.");
            LinkedInApi.checkContent(preview.text, preview.source, preview.title, preview.description);
            store.savePreview(preview);
            if (!store.begin(preview))
                throw new LinkedInApi.Failure(LinkedInApi.Kind.BUSY, "This preview was already published or has an unresolved attempt. Check its status before publishing.");
            started = true;
            String id = api.publish(session.token, new LinkedInApi.Account(session.sub, session.name),
                    session.version, preview.text, preview.source, preview.title, preview.description);
            confirmed = true;
            long at = System.currentTimeMillis();
            store.complete(preview, session, id, at);
            return store.preview(preview.postId);
        } catch (LinkedInApi.Failure failure) {
            try {
                if (started) store.mark(preview.postId, failure.kind == LinkedInApi.Kind.UNCERTAIN ? UNCERTAIN : DRAFT);
                if (failure.kind == LinkedInApi.Kind.AUTH) {
                    LinkedInSession session = store.session();
                    if (session != null) store.saveSession(session.invalidated());
                }
            } catch (Exception ignored) { /* SENDING stays durable and is recovered as UNCERTAIN. */ }
            throw failure;
        } catch (Exception failure) {
            if (started) {
                try { store.mark(preview.postId, UNCERTAIN); } catch (Exception ignored) { }
                throw new LinkedInApi.Failure(LinkedInApi.Kind.UNCERTAIN, confirmed
                        ? "LinkedIn confirmed publication (HTTP 201), but saving its receipt failed. Check your feed; do not repost."
                        : "The publication outcome could not be saved. Check LinkedIn before allowing another attempt.");
            }
            throw storage();
        } finally { active.set(false); }
    }
}
