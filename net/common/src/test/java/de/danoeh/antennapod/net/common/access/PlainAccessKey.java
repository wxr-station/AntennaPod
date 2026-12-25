package de.danoeh.antennapod.net.common.access;

import java.security.GeneralSecurityException;
import java.security.UnrecoverableKeyException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

class PlainAccessKey implements AccessKey {
    byte[] key = new byte[32];
    boolean fails = false;

    @Override
    public SecretKey get() throws GeneralSecurityException {
        if (fails) {
            throw new GeneralSecurityException("busy");
        } else if (key == null) {
            throw new UnrecoverableKeyException("broken");
        }
        return new SecretKeySpec(key, "AES");
    }

    @Override
    public void delete() {
        key = new byte[32];
        key[0] = 1;
    }
}
