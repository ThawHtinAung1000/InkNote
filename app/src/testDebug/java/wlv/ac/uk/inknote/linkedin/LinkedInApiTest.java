package wlv.ac.uk.inknote.linkedin;

import org.json.JSONObject;
import org.junit.Test;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.junit.Assert.*;

public final class LinkedInApiTest {
    private static final String TOKEN = "mock-runtime-token";
    private static final LinkedInApi.Account ACCOUNT = new LinkedInApi.Account("member-7", "Test member");
    private static final class MockHttp implements LinkedInApi.Transport {
        LinkedInApi.Response response = new LinkedInApi.Response(200, "{\"sub\":\"member-7\",\"name\":\"Test member\"}", "");
        String method, url, body;
        Map<String, String> headers;
        int calls;
        IOException failure;
        @Override public LinkedInApi.Response execute(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
            calls++; this.method = method; this.url = url; this.headers = headers;
            this.body = body == null ? null : new String(body, StandardCharsets.UTF_8);
            if (failure != null) throw failure;
            return response;
        }
    }
    @Test public void optionalExpiryHonorsTimezoneAndNeverInventsALifetime() throws Exception {
        assertNull(LinkedInApi.parseExpiry(""));
        assertEquals(java.time.Instant.parse("2026-12-31T17:29:00Z").toEpochMilli(),
                LinkedInApi.parseExpiry("2026-12-31T23:59:00+06:30").longValue());
        for (String value : new String[]{"2026-12-31", "tomorrow", "2026-12-31T23:59:00"}) {
            try { LinkedInApi.parseExpiry(value); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.INPUT, failure.kind); }
        }
    }
    @Test public void validatesRuntimeTokenUsingUserinfoSubject() throws Exception {
        MockHttp http = new MockHttp();
        LinkedInApi.Account account = new LinkedInApi(http).validate(TOKEN);
        assertEquals("member-7", account.sub); assertEquals("Test member", account.name);
        assertEquals("urn:li:person:member-7", account.author());
        assertEquals("GET", http.method); assertEquals("https://api.linkedin.com/v2/userinfo", http.url);
        assertEquals("Bearer " + TOKEN, http.headers.get("Authorization"));
    }
    @Test public void invalidTokenAndMissingProfilePermissionsAreDistinct() {
        for (int code : new int[]{401, 403, 429}) {
            MockHttp http = new MockHttp(); http.response = new LinkedInApi.Response(code, "not logged", "");
            try { new LinkedInApi(http).validate(TOKEN); fail(); }
            catch (LinkedInApi.Failure failure) {
                assertEquals(code == 401 ? LinkedInApi.Kind.AUTH : code == 403 ? LinkedInApi.Kind.PERMISSION : LinkedInApi.Kind.RATE_LIMIT, failure.kind);
                assertFalse(failure.getMessage().contains(TOKEN));
            }
        }
    }
    @Test public void incompleteProfileDoesNotValidate() {
        MockHttp http = new MockHttp(); http.response = new LinkedInApi.Response(200, "{\"name\":\"Test\"}", "");
        try { new LinkedInApi(http).validate(TOKEN); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.REMOTE, failure.kind); }
    }
    @Test public void textPayloadPreservesBurmeseParagraphsUnicodeQuotesAndLiteralSyntax() throws Exception {
        String text = "မြန်မာ စာ 😀 \"quotes\"\n\nSecond paragraph\n@[literal](text) #tag |{}<>\\*_~";
        MockHttp http = new MockHttp(); http.response = new LinkedInApi.Response(201, "", "urn:li:share:42");
        assertEquals("urn:li:share:42", new LinkedInApi(http).publish(TOKEN, ACCOUNT, "202610", text, "", "", ""));
        assertEquals("POST", http.method); assertEquals("https://api.linkedin.com/rest/posts", http.url);
        assertEquals("application/json", http.headers.get("Content-Type"));
        assertEquals("2.0.0", http.headers.get("X-Restli-Protocol-Version"));
        assertEquals("202610", http.headers.get("LinkedIn-Version"));
        JSONObject payload = new JSONObject(http.body);
        assertEquals(LinkedInApi.commentary(text), payload.getString("commentary"));
        assertTrue(payload.getString("commentary").startsWith("မြန်မာ စာ 😀 \"quotes\"\n\n"));
        assertTrue(payload.getString("commentary").contains("\\@\\[literal\\]\\(text\\)"));
        assertEquals(text, unescape(payload.getString("commentary")));
        assertEquals(ACCOUNT.author(), payload.getString("author"));
        assertEquals("PUBLIC", payload.getString("visibility"));
        assertEquals("PUBLISHED", payload.getString("lifecycleState"));
        assertFalse(payload.getBoolean("isReshareDisabledByAuthor"));
        JSONObject distribution = payload.getJSONObject("distribution");
        assertEquals("MAIN_FEED", distribution.getString("feedDistribution"));
        assertEquals(0, distribution.getJSONArray("targetEntities").length());
        assertEquals(0, distribution.getJSONArray("thirdPartyDistributionChannels").length());
        assertFalse(payload.has("content"));
    }
    private static String unescape(String value) {
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == '\\') i++;
            plain.append(value.charAt(i));
        }
        return plain.toString();
    }
    @Test public void optionalLinkCardIsExplicitAndDoesNotScrape() throws Exception {
        JSONObject payload = new JSONObject(LinkedInApi.payload(ACCOUNT, "Excerpt", "https://example.com/blog", "မြန်မာ \"title\"", "Two\nlines"));
        JSONObject article = payload.getJSONObject("content").getJSONObject("article");
        assertEquals("https://example.com/blog", article.getString("source"));
        assertEquals("မြန်မာ \"title\"", article.getString("title"));
        assertEquals("Two\nlines", article.getString("description"));
        assertFalse(article.has("thumbnail"));
    }
    @Test public void oversizedAndEscapeExpandedContentAreRejectedBeforeHttp() {
        for (String text : new String[]{"a".repeat(3001), "#".repeat(1501), "😀".repeat(1501)}) {
            MockHttp http = new MockHttp();
            try { new LinkedInApi(http).publish(TOKEN, ACCOUNT, "202610", text, "", "", ""); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.INPUT, failure.kind); }
            assertEquals(0, http.calls);
        }
    }
    @Test public void exactBudgetIsAllowedAndNoTruncationOccurs() throws Exception {
        String text = "က".repeat(3000);
        assertEquals(text, new JSONObject(LinkedInApi.payload(ACCOUNT, text, "", "", "")).getString("commentary"));
        assertEquals("Title\n\nBody\n\nNext", LinkedInApi.initialText("Title", "Body\n\nNext"));
    }
    @Test public void malformedUnicodeEmptyContentAndInvalidUrlFailLocally() {
        for (String text : new String[]{"", "   ", "\uD800"}) {
            try { LinkedInApi.payload(ACCOUNT, text, "", "", ""); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.INPUT, failure.kind); }
        }
        try { LinkedInApi.payload(ACCOUNT, "Text", "file:///private/blog", "title", ""); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.INPUT, failure.kind); }
    }
    @Test public void missingPostingPermissionDoesNotMeanInvalidProfile() throws Exception {
        MockHttp http = new MockHttp(); LinkedInApi api = new LinkedInApi(http);
        api.validate(TOKEN);
        http.response = new LinkedInApi.Response(403, "not logged", "");
        try { api.publish(TOKEN, ACCOUNT, "202610", "Ready", "", "", ""); fail(); }
        catch (LinkedInApi.Failure failure) {
            assertEquals(LinkedInApi.Kind.PERMISSION, failure.kind);
            assertTrue(failure.getMessage().contains("w_member_social"));
        }
    }
    @Test public void timeoutAndServerFailureAreUncertainAndNeverRetried() {
        MockHttp http = new MockHttp(); http.failure = new SocketTimeoutException("mock");
        try { new LinkedInApi(http).publish(TOKEN, ACCOUNT, "202610", "Ready", "", "", ""); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.UNCERTAIN, failure.kind); }
        assertEquals(1, http.calls);
        for (int code : new int[]{200, 202, 302, 408, 500, 503}) {
            http = new MockHttp(); http.response = new LinkedInApi.Response(code, "", "");
            try { new LinkedInApi(http).publish(TOKEN, ACCOUNT, "202610", "Ready", "", "", ""); fail(); }
            catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.UNCERTAIN, failure.kind); }
            assertEquals(1, http.calls);
        }
    }
    @Test public void authenticationAndRateLimitFailuresAreActionable() {
        for (int code : new int[]{401, 429}) {
            MockHttp http = new MockHttp(); http.response = new LinkedInApi.Response(code, "", "");
            try { new LinkedInApi(http).publish(TOKEN, ACCOUNT, "202610", "Ready", "", "", ""); fail(); }
            catch (LinkedInApi.Failure failure) {
                assertEquals(code == 401 ? LinkedInApi.Kind.AUTH : LinkedInApi.Kind.RATE_LIMIT, failure.kind);
            }
            assertEquals(1, http.calls);
        }
    }
    @Test public void profileNetworkFailureIsSafeToValidateAgain() {
        MockHttp http = new MockHttp(); http.failure = new IOException("mock");
        try { new LinkedInApi(http).validate(TOKEN); fail(); }
        catch (LinkedInApi.Failure failure) { assertEquals(LinkedInApi.Kind.NETWORK, failure.kind); }
    }
}
