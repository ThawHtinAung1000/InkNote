package wlv.ac.uk.inknote.linkedin;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;

import wlv.ac.uk.inknote.data.local.InkNoteDbHelper;
import static org.junit.Assert.*;

/** All data and the Keystore alias are isolated; no real token or LinkedIn network is used. */
@RunWith(AndroidJUnit4.class)
public final class LinkedInStoreTest {
    private File directory;
    private IsolatedContext context;
    private InkNoteDbHelper helper;
    private LinkedInStore store;
    private String alias;
    private static final String TOKEN = "mock-device-runtime-token";

    @Before public void setup() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        directory = new File(target.getCacheDir(), "linkedin-test-" + UUID.randomUUID());
        assertTrue(directory.mkdirs());
        context = new IsolatedContext(target, directory);
        helper = new InkNoteDbHelper(context);
        alias = "inknote.linkedin.test." + UUID.randomUUID();
        store = new LinkedInStore(context, helper, alias);
    }
    @After public void cleanup() throws Exception {
        store.removeSession(); helper.close();
        SQLiteDatabase.deleteDatabase(context.getDatabasePath(InkNoteDbHelper.DATABASE_NAME));
        File[] files = directory.listFiles();
        if (files != null) for (File file : files) assertTrue(file.delete());
        assertTrue(directory.delete());
    }
    @Test public void keystoreEncryptionUsesFreshIvAndCanRemoveConnection() throws Exception {
        LinkedInSession input = new LinkedInSession(TOKEN, null, "202610", "member-7", "မြန်မာ member", true);
        store.saveSession(input);
        File ciphertext = new File(context.getNoBackupFilesDir(), "linkedin-connection.enc");
        byte[] first = Files.readAllBytes(ciphertext.toPath());
        assertFalse(new String(first, StandardCharsets.ISO_8859_1).contains(TOKEN));
        LinkedInSession read = store.session();
        assertEquals(TOKEN, read.token); assertNull(read.expiresAt);
        assertEquals(input.sub, read.sub); assertEquals(input.name, read.name); assertTrue(read.verified);
        store.saveSession(input);
        byte[] second = Files.readAllBytes(ciphertext.toPath());
        assertFalse(Arrays.equals(first, second));
        store.removeSession();
        assertNull(store.session()); assertFalse(ciphertext.exists());
    }
    @Test public void versionThreeMigrationPreservesBlogsFormattingTagsAndPhotos() {
        SQLiteDatabase database = helper.getWritableDatabase();
        insertBlog(database);
        database.execSQL("INSERT INTO post_attachments (id, post_id, relative_path, mime_type) VALUES (9, 7, 'photo.jpg', 'image/jpeg')");
        // Removing only the new tables yields the actual version-three schema.
        database.execSQL("DROP TABLE linkedin_publications");
        database.execSQL("DROP TABLE linkedin_previews");
        database.setVersion(3);
        helper.close();
        helper = new InkNoteDbHelper(context);
        store = new LinkedInStore(context, helper, alias);
        database = helper.getWritableDatabase();
        assertEquals(4, database.getVersion());
        try (Cursor cursor = database.rawQuery("SELECT title, body, body_format, tags_json, is_draft, is_favourite, created_at, updated_at FROM blog_posts WHERE id=7", null)) {
            assertTrue(cursor.moveToFirst());
            assertEquals("မြန်မာ title", cursor.getString(0)); assertEquals("Body\n\n\"quotes\"", cursor.getString(1));
            assertEquals("format-data", cursor.getString(2)); assertEquals("[\"tag\"]", cursor.getString(3));
            assertEquals(1, cursor.getInt(4)); assertEquals(1, cursor.getInt(5));
            assertEquals(100, cursor.getLong(6)); assertEquals(150, cursor.getLong(7));
        }
        try (Cursor cursor = database.rawQuery("SELECT relative_path FROM post_attachments WHERE post_id=7", null)) {
            assertTrue(cursor.moveToFirst()); assertEquals("photo.jpg", cursor.getString(0));
        }
        try (Cursor cursor = database.rawQuery("PRAGMA foreign_key_check", null)) { assertEquals(0, cursor.getCount()); }
        try (Cursor cursor = database.rawQuery("SELECT COUNT(*) FROM linkedin_publications", null)) {
            assertTrue(cursor.moveToFirst()); assertEquals(0, cursor.getInt(0));
        }
    }
    @Test public void previewJournalAndReceiptSurviveReopenAndLocalDeletion() throws Exception {
        SQLiteDatabase database = helper.getWritableDatabase(); insertBlog(database);
        LinkedInPublisher.Preview draft = new LinkedInPublisher.Preview(7, "မြန်မာ\n\n\"Preview\" 😀", "", "Title", "",
                LinkedInPublisher.DRAFT, "", "", 0);
        store.savePreview(draft);
        assertTrue(store.begin(draft)); assertFalse(store.begin(draft));
        store.savePreview(draft.edited("must not replace sending preview", "", "", ""));
        assertEquals(draft.text, store.preview(7).text);
        helper.close();
        helper = new InkNoteDbHelper(context); store = new LinkedInStore(context, helper, alias);
        LinkedInPublisher publisher = new LinkedInPublisher(new LinkedInApi((method, url, headers, body) -> {
            throw new AssertionError("No network is allowed in this test");
        }), store);
        assertEquals(LinkedInPublisher.UNCERTAIN, publisher.load(7, "unused", "").status);
        publisher.allowAnotherAttempt(7);
        assertTrue(store.begin(draft));
        LinkedInSession account = new LinkedInSession(TOKEN, null, "202610", "member-7", "Member", true);
        store.complete(draft, account, "urn:li:share:42", 999);
        assertEquals(LinkedInPublisher.PUBLISHED, store.preview(7).status);
        assertFalse(store.begin(draft));
        database = helper.getWritableDatabase(); database.delete("blog_posts", "id=7", null);
        assertNull(store.preview(7));
        try (Cursor cursor = database.rawQuery("SELECT post_id, restli_id, member_sub, account_name, published_at FROM linkedin_publications", null)) {
            assertTrue(cursor.moveToFirst()); assertTrue(cursor.isNull(0)); assertEquals("urn:li:share:42", cursor.getString(1));
            assertEquals("member-7", cursor.getString(2)); assertEquals("Member", cursor.getString(3));
            assertEquals(999, cursor.getLong(4)); assertEquals(1, cursor.getCount());
        }
    }
    private static void insertBlog(SQLiteDatabase database) {
        database.execSQL("INSERT INTO blog_posts (id, title, body, created_at, updated_at, is_draft, is_favourite, body_format, tags_json) VALUES (7, ?, ?, 100, 150, 1, 1, 'format-data', ?)",
                new Object[]{"မြန်မာ title", "Body\n\n\"quotes\"", "[\"tag\"]"});
    }
    private static final class IsolatedContext extends ContextWrapper {
        private final File directory;
        IsolatedContext(Context base, File directory) { super(base); this.directory = directory; }
        @Override public Context getApplicationContext() { return this; }
        @Override public File getNoBackupFilesDir() { return directory; }
        @Override public File getDatabasePath(String name) { return new File(directory, name); }
        @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory) {
            return openOrCreateDatabase(name, mode, factory, null);
        }
        @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory, DatabaseErrorHandler handler) {
            return SQLiteDatabase.openDatabase(getDatabasePath(name).getPath(), factory,
                    SQLiteDatabase.CREATE_IF_NECESSARY, handler);
        }
    }
}
