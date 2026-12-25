package de.danoeh.antennapod.net.common.access;

import java.io.IOException;
import java.security.GeneralSecurityException;
import javax.crypto.SecretKey;

interface AccessKey {
    SecretKey get() throws GeneralSecurityException, IOException;

    void delete();
}
