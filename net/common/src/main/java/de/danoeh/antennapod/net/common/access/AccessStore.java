package de.danoeh.antennapod.net.common.access;

import android.os.Build;
import android.security.KeyStoreException;
import android.util.AtomicFile;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.ProviderException;
import java.security.UnrecoverableKeyException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

class AccessStore {
    private static final String TAG = "AccessStore";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final File file;
    private final AccessKey key;
    private final Map<String, AccessGrant> grants = new ConcurrentHashMap<>();
    private final Set<String> notified = new HashSet<>();
    private PendingSignIn pending;
    private volatile boolean loaded;

    AccessStore(@NonNull File file, @NonNull AccessKey key) {
        this.file = file;
        this.key = key;
    }

    @Nullable
    AccessGrant getGrant(@NonNull String origin) throws IOException {
        load();
        return grants.get(origin);
    }

    synchronized void setGrant(@NonNull String origin, @NonNull AccessGrant grant) throws IOException {
        load();
        grants.put(origin, grant);
        notified.remove(origin);
        save();
    }

    synchronized void removeGrant(@NonNull String origin) throws IOException {
        load();
        if (grants.remove(origin) != null) {
            save();
        }
    }

    @Nullable
    synchronized PendingSignIn getPending() throws IOException {
        load();
        return pending;
    }

    synchronized void setPending(@Nullable PendingSignIn pending) throws IOException {
        load();
        this.pending = pending;
        save();
    }

    synchronized boolean isNotified(@NonNull String origin) throws IOException {
        load();
        return notified.contains(origin);
    }

    synchronized void setNotified(@NonNull String origin) throws IOException {
        load();
        if (notified.add(origin)) {
            save();
        }
    }

    private void load() throws IOException {
        if (loaded) {
            return;
        }
        synchronized (this) {
            if (loaded) {
                return;
            }
            AtomicFile stored = new AtomicFile(file);
            if (stored.getBaseFile().exists()) {
                try {
                    read(decrypt(stored.readFully()));
                } catch (AEADBadTagException | JSONException | IllegalArgumentException e) {
                    Log.e(TAG, "The stored login is unreadable: " + e.getClass().getSimpleName());
                    grants.clear();
                    notified.clear();
                    pending = null;
                }
            }
            loaded = true;
        }
    }

    private void read(String text) throws JSONException {
        JSONObject json = new JSONObject(text);
        JSONObject storedGrants = json.getJSONObject("grants");
        for (Iterator<String> origins = storedGrants.keys(); origins.hasNext(); ) {
            String origin = origins.next();
            grants.put(origin, AccessGrant.fromJson(storedGrants.getJSONObject(origin)));
        }
        JSONArray storedNotified = json.getJSONArray("notified");
        for (int i = 0; i < storedNotified.length(); i++) {
            notified.add(storedNotified.getString(i));
        }
        pending = json.has("pending") ? PendingSignIn.fromJson(json.getJSONObject("pending")) : null;
    }

    private void save() {
        AtomicFile stored = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            JSONObject storedGrants = new JSONObject();
            for (Map.Entry<String, AccessGrant> grant : grants.entrySet()) {
                storedGrants.put(grant.getKey(), grant.getValue().toJson());
            }
            byte[] encrypted = encrypt(new JSONObject()
                    .put("grants", storedGrants)
                    .put("notified", new JSONArray(notified))
                    .putOpt("pending", pending == null ? null : pending.toJson())
                    .toString());
            out = stored.startWrite();
            out.write(encrypted);
            stored.finishWrite(out);
        } catch (IOException | JSONException e) {
            Log.e(TAG, "Unable to store the login: " + e.getClass().getSimpleName());
            if (out != null) {
                stored.failWrite(out);
            }
        }
    }

    private String decrypt(byte[] stored) throws IOException, AEADBadTagException {
        if (stored.length <= IV_BYTES) {
            throw new IllegalArgumentException("The stored login is cut off");
        }
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, key.get(), new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
            return new String(cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (AEADBadTagException e) {
            throw e;
        } catch (GeneralSecurityException | ProviderException e) {
            throw keyFailed(e);
        }
    }

    private byte[] encrypt(String text) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key.get());
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            byte[] result = Arrays.copyOf(iv, iv.length + encrypted.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);
            return result;
        } catch (GeneralSecurityException | ProviderException e) {
            throw keyFailed(e);
        }
    }

    private IOException keyFailed(Exception e) {
        if (isBrokenKey(e)) {
            key.delete();
        }
        return new IOException("The Keystore failed", e);
    }

    private static boolean isBrokenKey(Exception e) {
        if (!(e instanceof UnrecoverableKeyException) && !(e instanceof InvalidKeyException)) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof KeyStoreException && ((KeyStoreException) cause).isTransientFailure()) {
                    return false;
                }
            }
        }
        return true;
    }
}
