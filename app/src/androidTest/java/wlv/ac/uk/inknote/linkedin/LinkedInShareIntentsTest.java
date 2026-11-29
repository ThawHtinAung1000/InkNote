package wlv.ac.uk.inknote.linkedin;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** Captures all outgoing intents. These tests never launch LinkedIn or publish a post. */
@RunWith(AndroidJUnit4.class)
public final class LinkedInShareIntentsTest {
    private static final String TEXT = "မြန်မာ 😀 \"quotes\"\n\n@[literal](text) #tag \\ next";
    @Test public void opensLinkedInWithExactPlainTextAndNoAccountCredentials() {
        List<Intent> requests = new ArrayList<>();
        assertEquals(LinkedInShareIntents.Destination.LINKEDIN, LinkedInShareIntents.open(requests::add, TEXT, "Share"));
        assertEquals(1, requests.size());
        Intent request = requests.get(0);
        assertEquals(Intent.ACTION_SEND, request.getAction());
        assertEquals("text/plain", request.getType());
        assertEquals(LinkedInShareIntents.LINKEDIN_PACKAGE, request.getPackage());
        assertEquals(TEXT, request.getStringExtra(Intent.EXTRA_TEXT));
        assertNull(request.getData()); assertEquals(1, request.getExtras().size());
    }
    @Test public void missingLinkedInFallsBackToAnUnrestrictedSystemChooser() {
        List<Intent> requests = new ArrayList<>();
        LinkedInShareIntents.Destination result = LinkedInShareIntents.open(intent -> {
            requests.add(intent);
            if (requests.size() == 1) throw new ActivityNotFoundException("mock missing LinkedIn");
        }, TEXT, "Choose a sharing app");
        assertEquals(LinkedInShareIntents.Destination.CHOOSER, result);
        assertEquals(2, requests.size());
        Intent chooser = requests.get(1);
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Intent content = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertNotNull(content); assertNull(content.getPackage());
        assertEquals(TEXT, content.getStringExtra(Intent.EXTRA_TEXT));
    }
    @Test public void securityRejectionAlsoFallsBackWithoutLosingContent() {
        List<Intent> requests = new ArrayList<>();
        assertEquals(LinkedInShareIntents.Destination.CHOOSER, LinkedInShareIntents.open(intent -> {
            requests.add(intent);
            if (requests.size() == 1) throw new SecurityException("mock refusal");
        }, TEXT, "Share"));
        Intent content = requests.get(1).getParcelableExtra(Intent.EXTRA_INTENT);
        assertNotNull(content); assertEquals(TEXT, content.getStringExtra(Intent.EXTRA_TEXT));
    }
    @Test public void noShareHandlerReportsUnavailableWithoutRetryingRepeatedly() {
        int[] attempts = {0};
        assertEquals(LinkedInShareIntents.Destination.UNAVAILABLE, LinkedInShareIntents.open(intent -> {
            attempts[0]++; throw new ActivityNotFoundException("mock no handlers");
        }, TEXT, "Share"));
        assertEquals(2, attempts[0]);
    }
    @Test public void websiteFallbackNeverPutsPrivateBlogTextInTheUrl() {
        Intent website = LinkedInShareIntents.websiteIntent();
        assertEquals(Intent.ACTION_VIEW, website.getAction());
        assertEquals("https://www.linkedin.com/feed/", website.getDataString());
        assertTrue(website.hasCategory(Intent.CATEGORY_BROWSABLE));
        assertNull(website.getExtras());
    }
}
