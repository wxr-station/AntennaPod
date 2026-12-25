package de.danoeh.antennapod.net.common.access;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class AccessStoreTest {
    private static final String ORIGIN = "https://podcasts.example.com";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final PlainAccessKey key = new PlainAccessKey();
    private File file;

    @Before
    public void setUp() throws IOException {
        file = new File(folder.getRoot(), "access");
        AccessStore store = new AccessStore(file, key);
        store.setGrant(ORIGIN, new AccessGrant("client", "secret-access", "secret-refresh", 42));
        store.setNotified("https://other.example.com");
        store.setPending(new PendingSignIn(ORIGIN, "client", "verifier", "state"));
    }

    @Test
    public void testSurvivesRestart() throws IOException {
        AccessStore store = new AccessStore(file, key);
        assertEquals("secret-access", store.getGrant(ORIGIN).accessToken);
        assertEquals("secret-refresh", store.getGrant(ORIGIN).refreshToken);
        assertEquals(42, store.getGrant(ORIGIN).expiresAt);
        assertTrue(store.isNotified("https://other.example.com"));
        assertEquals("verifier", store.getPending().verifier);
    }

    @Test
    public void testIsEncrypted() throws IOException {
        String stored = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
        assertFalse(stored.contains("secret"));
        assertFalse(stored.contains("example"));
    }

    @Test
    public void testKeystoreFailingForAMomentKeepsLogin() throws IOException {
        AccessStore store = new AccessStore(file, key);
        key.fails = true;
        assertThrows(IOException.class, () -> store.getGrant(ORIGIN));
        key.fails = false;
        assertEquals("secret-access", store.getGrant(ORIGIN).accessToken);
    }

    @Test
    public void testBrokenKeyIsReplaced() throws IOException {
        AccessStore store = new AccessStore(file, key);
        key.key = null;
        assertThrows(IOException.class, () -> store.getGrant(ORIGIN));
        assertNull(store.getGrant(ORIGIN));
        store.setGrant(ORIGIN, new AccessGrant("client", "new", null, 1));
        assertEquals("new", new AccessStore(file, key).getGrant(ORIGIN).accessToken);
        assertNull(new AccessStore(file, key).getGrant(ORIGIN).refreshToken);
    }

    @Test
    public void testDamagedFileMeansNoLogin() throws IOException {
        Files.write(file.toPath(), new byte[] {1, 2, 3});
        assertNull(new AccessStore(file, key).getGrant(ORIGIN));
        Files.write(file.toPath(), new byte[100]);
        assertNull(new AccessStore(file, key).getGrant(ORIGIN));
    }
}
