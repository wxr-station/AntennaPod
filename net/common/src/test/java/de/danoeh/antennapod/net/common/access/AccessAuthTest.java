package de.danoeh.antennapod.net.common.access;

import android.net.Uri;
import androidx.annotation.NonNull;
import de.danoeh.antennapod.model.download.DownloadRequest;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.net.common.BasicAuthorizationInterceptor;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class AccessAuthTest {
    private static final String REDIRECT_URI = "app:/oauth/callback";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final FakeAccessServer server = new FakeAccessServer();
    private final List<String> signInsNeeded = new ArrayList<>();
    private AccessStore store;
    private AccessAuth auth;
    private OkHttpClient client;

    @Before
    public void setUp() throws IOException {
        server.start();
        store = new AccessStore(new File(folder.getRoot(), "access"), new PlainAccessKey());
        auth = new AccessAuth(store, new AccessOAuth() {
            @NonNull
            @Override
            OkHttpClient baseClient() {
                return client;
            }
        });
        auth.setListener(signInsNeeded::add);
        OkHttpClient.Builder builder = server.client().newBuilder();
        builder.addInterceptor(new BasicAuthorizationInterceptor());
        auth.protect(builder);
        client = builder.build();
    }

    @After
    public void tearDown() throws IOException {
        server.stop();
    }

    @Test
    public void testSignIn() throws IOException {
        assertEquals(401, get("/feed.xml"));
        assertEquals(server.origin(), auth.getSignInOrigin(server.origin() + "/feed.xml"));

        HttpUrl page = HttpUrl.get(auth.startSignIn(server.origin(), "AntennaPod", REDIRECT_URI));
        assertEquals("/authorize", page.encodedPath());
        assertEquals("S256", page.queryParameter("code_challenge_method"));
        assertEquals(server.origin(), page.queryParameter("resource"));
        assertEquals(REDIRECT_URI, page.queryParameter("redirect_uri"));

        assertEquals(server.origin(), auth.finishSignIn(
                Uri.parse(REDIRECT_URI + "?code=code&state=" + page.queryParameter("state")), REDIRECT_URI));
        assertNull(auth.getSignInOrigin(server.origin() + "/feed.xml"));
        assertTrue(auth.isBehindAccess(server.origin() + "/feed.xml"));
        assertEquals(200, get("/feed.xml"));
    }

    @Test
    public void testUnknownRedirectChangesNothing() throws IOException {
        auth.startSignIn(server.origin(), "AntennaPod", REDIRECT_URI);
        assertNull(auth.finishSignIn(Uri.parse(REDIRECT_URI + "?code=code&state=other"), REDIRECT_URI));
        assertNull(auth.finishSignIn(Uri.parse("app:x"), REDIRECT_URI));
        assertNotNull(store.getPending());
    }

    @Test
    public void testDeclinedSignIn() throws IOException {
        HttpUrl page = HttpUrl.get(auth.startSignIn(server.origin(), "AntennaPod", REDIRECT_URI));
        assertNull(auth.finishSignIn(Uri.parse(REDIRECT_URI + "?error=access_denied&state="
                + page.queryParameter("state")), REDIRECT_URI));
        assertNull(store.getGrant(server.origin()));
    }

    @Test
    public void testExpiredTokenIsRefreshedBeforeTheRequest() throws IOException {
        signedIn(0);
        assertEquals(200, get("/feed.xml"));
        assertEquals("access-2", server.requestsTo("/feed.xml").get(0).getHeader("cf-access-token"));
        assertEquals("refresh-2", store.getGrant(server.origin()).refreshToken);
        assertTrue(signInsNeeded.isEmpty());
    }

    @Test
    public void testResumedDownloadGetsNewToken() throws IOException {
        signedIn(Long.MAX_VALUE);
        assertEquals(200, get("/episode.mp4"));
        server.accessToken = "expired in the meantime";
        Request request = new Request.Builder().url(server.origin() + "/episode.mp4")
                .header("Range", "bytes=4-").build();
        try (Response response = client.newCall(request).execute()) {
            assertEquals(206, response.code());
            assertEquals(FakeAccessServer.FILE.substring(4), response.body().string());
        }
    }

    @Test
    public void testParallelRequestsRefreshOnce() throws Exception {
        signedIn(Long.MAX_VALUE);
        server.accessToken = "revoked";
        ExecutorService executor = Executors.newFixedThreadPool(8);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            results.add(executor.submit(() -> get("/feed.xml")));
        }
        for (Future<Integer> result : results) {
            assertEquals(200, (int) result.get());
        }
        executor.shutdown();
        assertEquals(1, server.requestsTo("/token").size());
    }

    @Test
    public void testEndedSessionNeedsSignIn() throws IOException {
        signedIn(Long.MAX_VALUE);
        server.accessToken = "over";
        server.refreshToken = "over";
        assertEquals(401, get("/feed.xml"));
        assertEquals(List.of(server.origin()), signInsNeeded);
        assertNull(store.getGrant(server.origin()));

        assertTrue(auth.shouldNotify(server.origin()));
        auth.setNotified(server.origin());
        assertFalse(auth.shouldNotify(server.origin()));
        signedIn(Long.MAX_VALUE);
        assertTrue(auth.shouldNotify(server.origin()));
    }

    @Test
    public void testUnreachableAccessKeepsLogin() throws IOException {
        signedIn(0);
        server.accessToken = "newer";
        server.isTokenEndpointDown = true;
        assertThrows(IOException.class, () -> get("/feed.xml"));
        assertEquals("refresh-1", store.getGrant(server.origin()).refreshToken);
        assertTrue(signInsNeeded.isEmpty());
    }

    @Test
    public void testNewSubscriptionAsksItself() throws IOException {
        DownloadRequest feed = new DownloadRequest("/tmp/feed", server.origin() + "/feed.xml", "Feed", 0,
                Feed.FEEDFILETYPE_FEED, null, null, null, true);
        try (Response response = client.newCall(new Request.Builder().url(feed.getSource()).tag(feed).build())
                .execute()) {
            assertEquals(401, response.code());
        }
        assertTrue(signInsNeeded.isEmpty());
        assertEquals(server.origin(), auth.getSignInOrigin(feed.getSource()));
    }

    @Test
    public void testTokenStaysWithItsServer() throws Exception {
        signedIn(Long.MAX_VALUE);
        try (MockWebServer other = new MockWebServer()) {
            other.enqueue(new MockResponse());
            other.enqueue(new MockResponse());
            other.start();
            String plainHttp = other.url("/").newBuilder().host("localhost").build().toString();

            server.redirectTo = plainHttp;
            assertEquals(200, get("/picture.jpg"));
            assertNull(other.takeRequest().getHeader("cf-access-token"));

            try (Response response = client.newCall(new Request.Builder().url(plainHttp).build()).execute()) {
                assertEquals(200, response.code());
            }
            assertNull(other.takeRequest().getHeader("cf-access-token"));
        }
        assertFalse(auth.isBehindAccess(server.origin().replace("https", "http")));
    }

    @Test
    public void testRedirectFromAnotherServer() throws Exception {
        signedIn(0);
        try (MockWebServer other = new MockWebServer()) {
            other.enqueue(new MockResponse().setResponseCode(302)
                    .addHeader("Location", server.origin() + "/episode.mp4"));
            other.enqueue(new MockResponse().setResponseCode(302)
                    .addHeader("Location", server.origin() + "/episode.mp4"));
            other.start();
            server.accessToken = "revoked";
            try (Response response = client.newCall(new Request.Builder().url(other.url("/")).build()).execute()) {
                assertEquals(200, response.code());
            }
            assertNull(other.takeRequest().getHeader("cf-access-token"));
        }
    }

    @Test
    public void testServerWithoutAccess() throws IOException {
        server.isProtected = false;
        assertEquals(200, get("/feed.xml"));
        assertEquals(1, server.requests.size());
        assertNull(server.requests.get(0).getHeader("cf-access-token"));
        assertFalse(auth.isBehindAccess(server.origin() + "/feed.xml"));
    }

    @Test
    public void testBasicAuthStillWorks() throws IOException {
        server.isProtected = false;
        server.requiresBasicAuth = true;
        DownloadRequest feed = new DownloadRequest("/tmp/feed", server.origin() + "/feed.xml", "Feed", 1,
                Feed.FEEDFILETYPE_FEED, "user", "password", null, true);
        try (Response response = client.newCall(new Request.Builder().url(feed.getSource()).tag(feed).build())
                .execute()) {
            assertEquals(401, response.code());
        }
        List<RecordedRequest> requests = server.requestsTo("/feed.xml");
        assertEquals(3, requests.size());
        assertTrue(requests.get(1).getHeader("Authorization").startsWith("Basic "));
        assertTrue(signInsNeeded.isEmpty());
        assertNull(auth.getSignInOrigin(feed.getSource()));
    }

    @Test
    public void testAccessRemovedFromServer() throws IOException {
        assertEquals(401, get("/feed.xml"));
        server.isProtected = false;
        assertEquals(200, get("/feed.xml"));
        assertNull(auth.getSignInOrigin(server.origin() + "/feed.xml"));
    }

    @Test
    public void testChallengeStartsWithLetterOrDigit() {
        for (int i = 0; i < 500; i++) {
            String challenge = AccessOAuth.codeChallenge(AccessOAuth.newCodeVerifier());
            assertTrue(Character.isLetterOrDigit(challenge.charAt(0)));
        }
    }

    private void signedIn(long expiresAt) throws IOException {
        store.setGrant(server.origin(), new AccessGrant("client", "access-1", "refresh-1", expiresAt));
    }

    private int get(String path) throws IOException {
        try (Response response = client.newCall(new Request.Builder().url(server.origin() + path).build())
                .execute()) {
            return response.code();
        }
    }
}
