package wlv.ac.uk.inknote.linkedin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Debug-only client. Never logs headers, tokens, response bodies, or request content. */
public final class LinkedInApi {
    public static final int MAX_COMMENTARY = 3000;
    public static final String DEFAULT_VERSION = "202610";
    private static final String BASE = "https://api.linkedin.com";
    private static final String RESERVED = "|{}@[]()<>#\\*_~";

    public enum Kind { AUTH, PERMISSION, RATE_LIMIT, NETWORK, UNCERTAIN, INPUT, REMOTE, STORAGE, BUSY }
    public static final class Failure extends Exception {
        public final Kind kind;
        public Failure(Kind kind, String message) { super(message); this.kind = kind; }
    }
    public static final class Account {
        public final String sub, name;
        public Account(String sub, String name) { this.sub = sub; this.name = name; }
        public String author() { return "urn:li:person:" + sub; }
    }
    public static final class Response {
        public final int status;
        public final String body, postId;
        public Response(int status, String body, String postId) {
            this.status = status; this.body = body; this.postId = postId;
        }
    }
    public interface Transport {
        Response execute(String method, String url, Map<String, String> headers, byte[] body) throws IOException;
    }
    private final Transport transport;
    public LinkedInApi(Transport transport) { this.transport = transport; }

    public Account validate(String token) throws Failure {
        checkToken(token);
        Response response;
        try { response = transport.execute("GET", BASE + "/v2/userinfo", headers(token), null); }
        catch (IOException failure) { throw new Failure(Kind.NETWORK, "Cannot reach LinkedIn. Check your internet connection and validate again."); }
        if (response.status != 200) throw httpFailure(response.status, false);
        try {
            JSONObject data = new JSONObject(response.body);
            String sub = data.getString("sub");
            String name = data.optString("name", "");
            if (blank(sub) || sub.length() > 255 || sub.chars().anyMatch(Character::isISOControl))
                throw new JSONException("Invalid subject");
            if (blank(name)) name = (data.optString("given_name", "") + " " + data.optString("family_name", "")).trim();
            if (blank(name)) throw new Failure(Kind.PERMISSION, "LinkedIn returned no profile name. Import a token with openid and profile permissions.");
            return new Account(sub, name);
        } catch (JSONException failure) {
            throw new Failure(Kind.REMOTE, "LinkedIn returned an incomplete profile. No connection was validated.");
        }
    }

    public String publish(String token, Account account, String version, String text,
                          String source, String title, String description) throws Failure {
        checkToken(token);
        if (!version.matches("[0-9]{4}(0[1-9]|1[0-2])"))
            throw new Failure(Kind.INPUT, "LinkedIn-Version must use YYYYMM format.");
        byte[] payload = payload(account, text, source, title, description).getBytes(StandardCharsets.UTF_8);
        Map<String, String> headers = headers(token);
        headers.put("Content-Type", "application/json");
        headers.put("X-Restli-Protocol-Version", "2.0.0");
        headers.put("LinkedIn-Version", version);
        Response response;
        try { response = transport.execute("POST", BASE + "/rest/posts", headers, payload); }
        catch (IOException failure) { throw uncertain(); }
        if (response.status != 201) throw httpFailure(response.status, true);
        return response.postId == null ? "" : response.postId;
    }

    public static String initialText(String title, String body) {
        return title == null || title.isEmpty() ? body : title + "\n\n" + body;
    }
    /** Escape little-text syntax before JSON serialization, preserving literal punctuation. */
    public static String commentary(String text) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (RESERVED.indexOf(c) >= 0) result.append('\\');
            result.append(c);
        }
        return result.toString();
    }
    /** Conservative UTF-16 wire budget, including little-text escapes; never truncates input. */
    public static int budget(String text) { return commentary(text).length(); }

    public static void checkContent(String text, String source, String title, String description) throws Failure {
        if (blank(text)) throw new Failure(Kind.INPUT, "Enter text for your LinkedIn post.");
        if (budget(text) > MAX_COMMENTARY) throw new Failure(Kind.INPUT, "Prepare an excerpt within the 3,000-character commentary budget. Your local blog is unchanged.");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= text.length() || !Character.isLowSurrogate(text.charAt(i))) throw new Failure(Kind.INPUT, "The preview contains an incomplete Unicode character.");
            } else if (Character.isLowSurrogate(c)) throw new Failure(Kind.INPUT, "The preview contains an incomplete Unicode character.");
        }
        if (!source.isEmpty()) {
            try {
                URI uri = new URI(source);
                if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null || uri.getUserInfo() != null) throw new Exception();
            } catch (Exception invalid) { throw new Failure(Kind.INPUT, "Enter a public http or https blog URL, or leave the URL empty."); }
            if (blank(title)) throw new Failure(Kind.INPUT, "Enter a title for the link card.");
        }
    }

    public static String payload(Account account, String text, String source, String title, String description) throws Failure {
        checkContent(text, source, title, description);
        if (account == null || blank(account.sub)) throw new Failure(Kind.AUTH, "Validate a LinkedIn account first.");
        try {
            JSONObject data = new JSONObject()
                    .put("author", account.author()).put("commentary", commentary(text))
                    .put("visibility", "PUBLIC")
                    .put("distribution", new JSONObject().put("feedDistribution", "MAIN_FEED")
                            .put("targetEntities", new JSONArray()).put("thirdPartyDistributionChannels", new JSONArray()))
                    .put("lifecycleState", "PUBLISHED").put("isReshareDisabledByAuthor", false);
            if (!source.isEmpty()) {
                JSONObject article = new JSONObject().put("source", source).put("title", title);
                if (!description.isEmpty()) article.put("description", description);
                data.put("content", new JSONObject().put("article", article));
            }
            return data.toString();
        } catch (JSONException failure) { throw new Failure(Kind.INPUT, "The post could not be encoded."); }
    }

    public static Long parseExpiry(String value) throws Failure {
        if (blank(value)) return null;
        try { return java.time.OffsetDateTime.parse(value.trim()).toInstant().toEpochMilli(); }
        catch (java.time.DateTimeException | ArithmeticException failure) {
            throw new Failure(Kind.INPUT, "Use an ISO expiry date/time with timezone, for example 2026-12-31T23:59:00+06:30, or leave expiry empty.");
        }
    }
    public static boolean blank(String value) {
        return value == null || value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c));
    }
    private static void checkToken(String token) throws Failure {
        if (blank(token) || token.chars().anyMatch(Character::isISOControl))
            throw new Failure(Kind.INPUT, "Paste only the access token, without a Bearer prefix or line breaks.");
    }
    private static Map<String, String> headers(String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + token);
        return headers;
    }
    private static Failure uncertain() {
        return new Failure(Kind.UNCERTAIN, "Publication outcome unknown. Check your LinkedIn feed before allowing another attempt. Nothing will retry automatically.");
    }
    private static Failure httpFailure(int status, boolean posting) {
        if (status == 401) return new Failure(Kind.AUTH, "LinkedIn rejected or expired this token (401). Import a replacement Postman access token and validate it.");
        if (status == 403) return new Failure(Kind.PERMISSION, posting
                ? "Posting forbidden (403). Enable Share on LinkedIn and grant w_member_social when generating a replacement token. Profile validation does not prove posting permission."
                : "Profile access forbidden (403). Enable Sign In with LinkedIn using OpenID Connect and grant openid and profile.");
        if (status == 429) return new Failure(Kind.RATE_LIMIT, "LinkedIn rate limit reached (429). Wait before trying manually; no automatic retry is scheduled.");
        if (posting && (status >= 500 || status >= 200 && status < 400 || status == 408)) return uncertain();
        return new Failure(Kind.REMOTE, "LinkedIn rejected the request (HTTP " + status + "). Check content, product permissions and the configured API version.");
    }

    public static final class UrlConnectionTransport implements Transport {
        @Override public Response execute(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            // Streaming disables HttpURLConnection's transparent POST replay. Redirects are never followed.
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(25000);
            connection.setUseCaches(false);
            connection.setRequestMethod(method);
            for (Map.Entry<String, String> header : headers.entrySet())
                connection.setRequestProperty(header.getKey(), header.getValue());
            try {
                if (body != null) {
                    connection.setDoOutput(true);
                    connection.setFixedLengthStreamingMode(body.length);
                    try (OutputStream output = connection.getOutputStream()) { output.write(body); }
                }
                int status = connection.getResponseCode();
                String id = connection.getHeaderField("x-restli-id");
                // 201 + header is sufficient; failure to read an unused response body must not prompt a repost.
                if ("POST".equals(method)) return new Response(status, "", id);
                InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
                if (input == null) return new Response(status, "", id);
                try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = stream.read(buffer)) != -1) {
                        if (output.size() + read > 65536) throw new IOException("Response too large");
                        output.write(buffer, 0, read);
                    }
                    return new Response(status, output.toString(StandardCharsets.UTF_8.name()), id);
                }
            } finally { connection.disconnect(); }
        }
    }
}
