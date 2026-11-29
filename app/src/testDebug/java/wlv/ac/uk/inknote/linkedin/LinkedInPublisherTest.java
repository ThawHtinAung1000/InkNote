package wlv.ac.uk.inknote.linkedin;

import org.junit.Test;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;
import static org.junit.Assert.*;

public final class LinkedInPublisherTest {
    static final class MemoryStore implements LinkedInPublisher.Store {
        LinkedInSession session = new LinkedInSession("mock-token", null, "202610", "member-7", "Test member", true);
        LinkedInPublisher.Preview preview = draft();
        String receiptId, receiptName; long receiptAt; int receipts;
        boolean failReceipt;
        @Override public synchronized LinkedInSession session() { return session; }
        @Override public synchronized void saveSession(LinkedInSession value) { session = value; }
        @Override public synchronized void removeSession() { session = null; }
        @Override public synchronized LinkedInPublisher.Preview preview(long id) { return preview; }
        @Override public synchronized void savePreview(LinkedInPublisher.Preview value) {
            if (preview == null || LinkedInPublisher.DRAFT.equals(preview.status)) preview = value;
        }
        @Override public synchronized boolean begin(LinkedInPublisher.Preview value) {
            if (!LinkedInPublisher.DRAFT.equals(preview.status)) return false;
            mark(value.postId, LinkedInPublisher.SENDING); return true;
        }
        @Override public synchronized void mark(long id, String status) {
            preview = new LinkedInPublisher.Preview(preview.postId, preview.text, preview.source, preview.title,
                    preview.description, status, preview.postIdHeader, preview.accountName, preview.publishedAt);
        }
        @Override public synchronized void complete(LinkedInPublisher.Preview value, LinkedInSession account, String id, long at) throws Exception {
            if (failReceipt) throw new IOException("mock disk failure");
            receipts++; receiptId = id; receiptName = account.name; receiptAt = at;
            preview = new LinkedInPublisher.Preview(value.postId, value.text, value.source, value.title,
                    value.description, LinkedInPublisher.PUBLISHED, id, account.name, at);
        }
    }
    static LinkedInPublisher.Preview draft() {
        return new LinkedInPublisher.Preview(5, "မြန်မာ\n\n\"Draft\" 😀", "", "Title", "", LinkedInPublisher.DRAFT, "", "", 0);
    }
    private static LinkedInPublisher publisher(MemoryStore store, int status) {
        return new LinkedInPublisher(new LinkedInApi((method, url, headers, body) ->
                new LinkedInApi.Response(status, "{\"sub\":\"member-7\",\"name\":\"Test member\"}", "urn:li:share:42")), store);
    }
    @Test public void successPersistsHeaderAccountAndTimeAndBlocksRepost() throws Exception {
        MemoryStore store = new MemoryStore(); LinkedInPublisher publisher = publisher(store, 201);
        LinkedInPublisher.Preview published = publisher.publish(draft(), "member-7");
        assertEquals(LinkedInPublisher.PUBLISHED, published.status); assertEquals("urn:li:share:42", store.receiptId);
        assertEquals("Test member", store.receiptName); assertTrue(store.receiptAt > 0); assertEquals(1, store.receipts);
        try { publisher.publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.BUSY, failure.kind); }
        assertEquals(1, store.receipts);
    }
    @Test public void simultaneousPublishAndConnectionChangesAreBlocked() throws Exception {
        MemoryStore store = new MemoryStore();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        LinkedInPublisher publisher = new LinkedInPublisher(new LinkedInApi((method, url, headers, body) -> {
            entered.countDown();
            try { if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("mock timed out"); }
            catch (InterruptedException failure) { throw new IOException("mock interrupted"); }
            return new LinkedInApi.Response(201, "", "urn:li:share:42");
        }), store);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = executor.submit(() -> {
                try { publisher.publish(draft(), "member-7"); }
                catch (LinkedInApi.Failure failure) { throw new AssertionError(failure); }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertTrue(publisher.isActive());
            try { publisher.publish(draft(), "member-7"); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.BUSY, failure.kind); }
            try { publisher.remove(); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.BUSY, failure.kind); }
            release.countDown(); first.get(5, TimeUnit.SECONDS); assertEquals(1, store.receipts);
        } finally { release.countDown(); executor.shutdownNow(); }
    }
    @Test public void uncertainTimeoutPreservesDraftAndRequiresExplicitAcknowledgement() throws Exception {
        MemoryStore store = new MemoryStore();
        int[] calls = {0};
        LinkedInPublisher publisher = new LinkedInPublisher(new LinkedInApi((method, url, headers, body) -> {
            calls[0]++; throw new SocketTimeoutException("mock");
        }), store);
        try { publisher.publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.UNCERTAIN, failure.kind); }
        assertEquals(draft().text, store.preview.text); assertEquals(LinkedInPublisher.UNCERTAIN, store.preview.status);
        try { publisher.publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.BUSY, failure.kind); }
        assertEquals(1, calls[0]);
        publisher.allowAnotherAttempt(5); assertEquals(LinkedInPublisher.DRAFT, store.preview.status);
    }
    @Test public void processDeathDuringSendRecoversAsUncertain() throws Exception {
        MemoryStore store = new MemoryStore(); store.mark(5, LinkedInPublisher.SENDING);
        LinkedInPublisher.Preview recovered = publisher(store, 201).load(5, "replacement", "New");
        assertEquals(LinkedInPublisher.UNCERTAIN, recovered.status); assertEquals(draft().text, recovered.text);
    }
    @Test public void permissionFailurePreservesPreviewWithoutInvalidatingProfile() throws Exception {
        MemoryStore store = new MemoryStore();
        try { publisher(store, 403).publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.PERMISSION, failure.kind); }
        assertEquals(draft().text, store.preview.text); assertEquals(LinkedInPublisher.DRAFT, store.preview.status);
        assertTrue(store.session.verified); assertEquals(0, store.receipts);
    }
    @Test public void rejectedTokenRequiresReplacementAndRetainsPreview() throws Exception {
        MemoryStore store = new MemoryStore();
        try { publisher(store, 401).publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.AUTH, failure.kind); }
        assertFalse(store.session.verified); assertEquals(draft().text, store.preview.text);
    }
    @Test public void unknownExpiryIsNeverInferredAndKnownExpiryBlocksBeforeHttp() throws Exception {
        MemoryStore store = new MemoryStore(); LinkedInPublisher publisher = publisher(store, 200);
        LinkedInSession validated = publisher.validate("replacement", null, "202610");
        assertNull(validated.expiresAt); assertTrue(validated.verified);
        store.session = new LinkedInSession("mock", 1L, "202610", "member-7", "Test member", true);
        try { publisher.publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.AUTH, failure.kind); }
        assertEquals(LinkedInPublisher.DRAFT, store.preview.status);
    }
    @Test public void invalidReplacementCannotLeavePreviousAccountConnected() {
        MemoryStore store = new MemoryStore();
        try { publisher(store, 401).validate("replacement", null, "202610"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.AUTH, failure.kind); }
        assertFalse(store.session.verified); assertEquals("", store.session.sub);
    }
    @Test public void accountChangedAfterApprovalCannotPublish() {
        MemoryStore store = new MemoryStore();
        try { publisher(store, 201).publish(draft(), "another-member"); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.INPUT, failure.kind); }
        assertTrue(store.session.verified);
        assertEquals(LinkedInPublisher.DRAFT, store.preview.status); assertEquals(0, store.receipts);
    }
    @Test public void receiptStorageFailureNeverEnablesAutomaticRepost() {
        MemoryStore store = new MemoryStore(); store.failReceipt = true;
        try { publisher(store, 201).publish(draft(), "member-7"); fail(); }
        catch (LinkedInApi.Failure failure) {
            assertEquals(LinkedInApi.Kind.UNCERTAIN, failure.kind);
            assertTrue(failure.getMessage().contains("HTTP 201"));
        }
        assertEquals(LinkedInPublisher.UNCERTAIN, store.preview.status);
    }
}
