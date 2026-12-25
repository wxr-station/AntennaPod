package de.danoeh.antennapod.net.common.access;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

class KeystoreAccessKey implements AccessKey {
    private static final String TAG = "KeystoreAccessKey";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "cloudflare_access";

    @Override
    public SecretKey get() throws GeneralSecurityException, IOException {
        SecretKey existing = (SecretKey) keyStore().getKey(ALIAS, null);
        if (existing != null) {
            return existing;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    @Override
    public void delete() {
        try {
            keyStore().deleteEntry(ALIAS);
        } catch (GeneralSecurityException | IOException e) {
            Log.e(TAG, "Unable to delete the key: " + e.getClass().getSimpleName());
        }
    }

    private static KeyStore keyStore() throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);
        return keyStore;
    }
}
