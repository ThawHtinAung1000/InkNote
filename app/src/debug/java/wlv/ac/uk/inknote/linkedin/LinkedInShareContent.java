package wlv.ac.uk.inknote.linkedin;

import java.net.URI;

/** Plain Android share text: no JSON or LinkedIn API markup escaping is applied. */
public final class LinkedInShareContent {
    public static final int MAX_LENGTH = 3000;
    public enum Problem { NONE, EMPTY, TOO_LONG, INVALID_URL, INVALID_UNICODE }
    private LinkedInShareContent() { }

    public static String fromBlog(String title, String body) {
        String text = body == null ? "" : body;
        return blank(title) ? text : title + (text.isEmpty() ? "" : "\n\n" + text);
    }
    public static String compose(String text, String url) {
        return blank(url) ? text : text + "\n\n" + url.trim();
    }
    public static boolean blank(String text) {
        return text == null || text.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c));
    }
    public static Problem validate(String text, String url) {
        if (blank(text)) return Problem.EMPTY;
        if (!blank(url)) {
            try {
                URI parsed = new URI(url.trim());
                if (!("https".equalsIgnoreCase(parsed.getScheme()) || "http".equalsIgnoreCase(parsed.getScheme()))
                        || parsed.getHost() == null || parsed.getUserInfo() != null) return Problem.INVALID_URL;
            } catch (Exception invalid) { return Problem.INVALID_URL; }
        }
        String payload = compose(text, url);
        if (payload.length() > MAX_LENGTH) return Problem.TOO_LONG;
        for (int i = 0; i < payload.length(); i++) {
            char value = payload.charAt(i);
            if (Character.isHighSurrogate(value)) {
                if (++i >= payload.length() || !Character.isLowSurrogate(payload.charAt(i))) return Problem.INVALID_UNICODE;
            } else if (Character.isLowSurrogate(value)) return Problem.INVALID_UNICODE;
        }
        return Problem.NONE;
    }
}
