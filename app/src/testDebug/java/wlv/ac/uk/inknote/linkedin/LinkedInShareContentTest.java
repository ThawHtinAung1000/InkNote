package wlv.ac.uk.inknote.linkedin;

import org.junit.Test;
import static org.junit.Assert.*;

public final class LinkedInShareContentTest {
    @Test public void preservesBurmeseEmojiQuotesParagraphsAndLiteralPunctuation() {
        String body = "မြန်မာ စာ 😀 \"quotes\"\n\n@[literal](text) #tag |{}<>\\*_~\nFinal paragraph";
        String prepared = LinkedInShareContent.fromBlog("ခေါင်းစဉ်", body);
        assertEquals("ခေါင်းစဉ်\n\n" + body, prepared);
        assertEquals(prepared, LinkedInShareContent.compose(prepared, ""));
        assertEquals(LinkedInShareContent.Problem.NONE, LinkedInShareContent.validate(prepared, ""));
        assertTrue(prepared.contains("@[literal](text)"));
    }
    @Test public void optionalTitleDoesNotAddAnEmptyParagraph() {
        assertEquals("Body\n\nNext", LinkedInShareContent.fromBlog(null, "Body\n\nNext"));
        assertEquals("Body", LinkedInShareContent.fromBlog("  ", "Body"));
        assertEquals("Title", LinkedInShareContent.fromBlog("Title", null));
    }
    @Test public void publicUrlIsAppendedWithoutChangingThePreparedText() {
        String text = "First\n\nSecond\n";
        assertEquals(text + "\n\nhttps://example.com/blog", LinkedInShareContent.compose(text, "  https://example.com/blog  "));
        assertEquals(LinkedInShareContent.Problem.NONE, LinkedInShareContent.validate(text, "https://example.com/blog"));
    }
    @Test public void longTextIsRejectedWithoutTruncatingTheOriginal() {
        String text = "က".repeat(3001);
        assertEquals(3001, LinkedInShareContent.fromBlog("", text).length());
        assertEquals(LinkedInShareContent.Problem.TOO_LONG, LinkedInShareContent.validate(text, ""));
        assertEquals(LinkedInShareContent.Problem.NONE, LinkedInShareContent.validate("က".repeat(3000), ""));
        assertEquals(LinkedInShareContent.Problem.TOO_LONG, LinkedInShareContent.validate("a".repeat(2990), "https://example.com"));
    }
    @Test public void plainPunctuationIsNotChargedForApiEscaping() {
        String text = "#".repeat(3000);
        assertEquals(LinkedInShareContent.Problem.NONE, LinkedInShareContent.validate(text, ""));
        assertEquals(text, LinkedInShareContent.compose(text, ""));
    }
    @Test public void incompleteUnicodeAndBlankPostsAreRejected() {
        assertEquals(LinkedInShareContent.Problem.EMPTY, LinkedInShareContent.validate("\n\u2003 ", ""));
        assertEquals(LinkedInShareContent.Problem.INVALID_UNICODE, LinkedInShareContent.validate("\uD800", ""));
        assertEquals(LinkedInShareContent.Problem.TOO_LONG, LinkedInShareContent.validate("😀".repeat(1501), ""));
    }
    @Test public void optionalUrlCannotContainLocalFilesOrCredentials() {
        for (String url : new String[]{"file:///private/blog", "javascript:alert(1)", "https://user:password@example.com", "https://", "not a URL"}) {
            assertEquals(LinkedInShareContent.Problem.INVALID_URL, LinkedInShareContent.validate("Text", url));
        }
        assertEquals(LinkedInShareContent.Problem.NONE, LinkedInShareContent.validate("Text", ""));
    }
}
