package wlv.ac.uk.inknote.linkedin;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import wlv.ac.uk.inknote.data.local.InkNoteDbHelper;
import wlv.ac.uk.inknote.utils.AppExecutors;

/** AES-256-GCM key stays in AndroidKeyStore. Only ciphertext resides in noBackupFilesDir. */
public final class LinkedInStore implements LinkedInPublisher.Store {
    private static final String ALIAS = "inknote.debug.linkedin.v1";
    private static final byte[] AAD = "inknote.linkedin.connection.v1".getBytes(StandardCharsets.UTF_8);
    private final AtomicFile credentials;
    private final InkNoteDbHelper helper;
    private final String alias;

    public LinkedInStore(Context context, InkNoteDbHelper helper) {
        this(context, helper, ALIAS);
    }
    // Unique aliases let device tests exercise Keystore without touching a real connection.
    LinkedInStore(Context context, InkNoteDbHelper helper, String alias) {
        credentials = new AtomicFile(new File(context.getNoBackupFilesDir(), "linkedin-connection.enc"));
        this.helper = helper;
        this.alias = alias;
    }
    private SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(alias)) return (SecretKey) store.getKey(alias, null);
        if (!create) throw new IllegalStateException("Connection key unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    @Override public synchronized LinkedInSession session() throws Exception {
        AppExecutors.requireWorkerThread();
        if (!credentials.getBaseFile().exists()) return null;
        byte[] encrypted = credentials.readFully();
        if (encrypted.length < 29) throw new IllegalStateException("Invalid connection");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, Arrays.copyOfRange(encrypted, 0, 12)));
        cipher.updateAAD(AAD);
        byte[] plaintext = cipher.doFinal(Arrays.copyOfRange(encrypted, 12, encrypted.length));
        try {
            JSONObject value = new JSONObject(new String(plaintext, StandardCharsets.UTF_8));
            return new LinkedInSession(value.getString("token"),
                    value.has("expires_at") ? value.getLong("expires_at") : null,
                    value.getString("version"), value.getString("sub"), value.getString("name"),
                    value.getBoolean("verified"));
        } finally { Arrays.fill(plaintext, (byte) 0); }
    }
    @Override public synchronized void saveSession(LinkedInSession value) throws Exception {
        AppExecutors.requireWorkerThread();
        JSONObject object = new JSONObject().put("token", value.token).put("version", value.version)
                .put("sub", value.sub).put("name", value.name).put("verified", value.verified);
        if (value.expiresAt != null) object.put("expires_at", value.expiresAt);
        byte[] plaintext = object.toString().getBytes(StandardCharsets.UTF_8);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        cipher.updateAAD(AAD);
        byte[] encrypted;
        try { encrypted = cipher.doFinal(plaintext); }
        finally { Arrays.fill(plaintext, (byte) 0); }
        FileOutputStream output = null;
        try {
            output = credentials.startWrite();
            output.write(cipher.getIV());
            output.write(encrypted);
            credentials.finishWrite(output);
        } catch (Exception failure) {
            if (output != null) credentials.failWrite(output);
            throw failure;
        }
    }
    @Override public synchronized void removeSession() throws Exception {
        AppExecutors.requireWorkerThread();
        // Delete the key even if deleting the ciphertext fails; old data is then unusable.
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(alias)) store.deleteEntry(alias);
        credentials.delete();
        if (credentials.getBaseFile().exists()) throw new IllegalStateException("Connection removal failed");
    }
    @Override public LinkedInPublisher.Preview preview(long id) {
        AppExecutors.requireWorkerThread();
        try (Cursor cursor = helper.getReadableDatabase().query("linkedin_previews", null,
                "post_id=?", new String[]{Long.toString(id)}, null, null, null)) {
            if (!cursor.moveToFirst()) return null;
            return new LinkedInPublisher.Preview(id, text(cursor, "commentary"), text(cursor, "source_url"),
                    text(cursor, "article_title"), text(cursor, "description"), text(cursor, "state"),
                    text(cursor, "restli_id"), text(cursor, "account_name"),
                    cursor.getLong(cursor.getColumnIndexOrThrow("published_at")));
        }
    }
    private static String text(Cursor cursor, String name) { return cursor.getString(cursor.getColumnIndexOrThrow(name)); }
    private static ContentValues fields(LinkedInPublisher.Preview preview) {
        ContentValues values = new ContentValues();
        values.put("commentary", preview.text); values.put("source_url", preview.source);
        values.put("article_title", preview.title); values.put("description", preview.description);
        return values;
    }
    @Override public void savePreview(LinkedInPublisher.Preview preview) {
        AppExecutors.requireWorkerThread();
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues values = fields(preview);
            database.update("linkedin_previews", values, "post_id=? AND state='DRAFT'",
                    new String[]{Long.toString(preview.postId)});
            values.put("post_id", preview.postId);
            database.insertWithOnConflict("linkedin_previews", null, values, SQLiteDatabase.CONFLICT_IGNORE);
            database.setTransactionSuccessful();
        } finally { database.endTransaction(); }
    }
    @Override public boolean begin(LinkedInPublisher.Preview preview) {
        AppExecutors.requireWorkerThread();
        ContentValues values = fields(preview);
        values.put("state", LinkedInPublisher.SENDING);
        return helper.getWritableDatabase().update("linkedin_previews", values, "post_id=? AND state='DRAFT'",
                new String[]{Long.toString(preview.postId)}) == 1;
    }
    @Override public void mark(long id, String state) {
        AppExecutors.requireWorkerThread();
        ContentValues values = new ContentValues();
        values.put("state", state);
        helper.getWritableDatabase().update("linkedin_previews", values,
                "post_id=? AND state != 'PUBLISHED'", new String[]{Long.toString(id)});
    }
    @Override public void complete(LinkedInPublisher.Preview preview, LinkedInSession account, String id, long at) {
        AppExecutors.requireWorkerThread();
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues receipt = new ContentValues();
            receipt.put("post_id", preview.postId); receipt.put("restli_id", id);
            receipt.put("member_sub", account.sub); receipt.put("account_name", account.name); receipt.put("published_at", at);
            database.insertOrThrow("linkedin_publications", null, receipt);
            ContentValues values = new ContentValues();
            values.put("state", LinkedInPublisher.PUBLISHED); values.put("restli_id", id);
            values.put("account_name", account.name); values.put("published_at", at);
            if (database.update("linkedin_previews", values, "post_id=?", new String[]{Long.toString(preview.postId)}) != 1)
                throw new IllegalStateException("Preview no longer exists");
            database.setTransactionSuccessful();
        } finally { database.endTransaction(); }
    }
}
