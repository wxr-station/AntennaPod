package de.danoeh.antennapod.net.common.access;

import androidx.annotation.NonNull;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

class FakeAccessServer extends Dispatcher {
    static final String FILE = "0123456789";

    final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    volatile boolean isProtected = true;
    volatile boolean isTokenEndpointDown = false;
    volatile boolean requiresBasicAuth = false;
    volatile String accessToken = "access-1";
    volatile String refreshToken = "refresh-1";
    volatile String redirectTo;

    private final HeldCertificate certificate =
            new HeldCertificate.Builder().addSubjectAlternativeName("localhost").build();
    private final MockWebServer server = new MockWebServer();
    private int issued = 1;

    void start() throws IOException {
        server.useHttps(new HandshakeCertificates.Builder().heldCertificate(certificate).build()
                .sslSocketFactory(), false);
        server.setDispatcher(this);
        server.start();
    }

    void stop() throws IOException {
        server.shutdown();
    }

    String origin() {
        return "https://localhost:" + server.getPort();
    }

    OkHttpClient client() {
        HandshakeCertificates trusted =
                new HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate()).build();
        return new OkHttpClient.Builder()
                .sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager())
                .build();
    }

    List<RecordedRequest> requestsTo(String path) {
        List<RecordedRequest> result = new ArrayList<>();
        for (RecordedRequest request : requests) {
            if (path.equals(request.getRequestUrl().encodedPath())) {
                result.add(request);
            }
        }
        return result;
    }

    @NonNull
    @Override
    public MockResponse dispatch(@NonNull RecordedRequest request) {
        requests.add(request);
        String path = request.getRequestUrl().encodedPath();
        switch (path) {
            case "/.well-known/oauth-protected-resource":
                return json("{'authorization_servers':['" + origin() + "']}");
            case "/.well-known/oauth-authorization-server":
                return json("{'authorization_endpoint':'" + origin() + "/authorize',"
                        + "'token_endpoint':'" + origin() + "/token'}");
            case "/cdn-cgi/access/oauth/registration":
                return json("{'client_id':'client'}");
            case "/token":
                return token(HttpUrl.get("https://form/?" + request.getBody().readUtf8()));
            default:
                return isProtected && !accessToken.equals(request.getHeader("cf-access-token"))
                        ? challenge(path) : file(request);
        }
    }

    private synchronized MockResponse token(HttpUrl form) {
        if (isTokenEndpointDown) {
            return new MockResponse().setResponseCode(503);
        }
        boolean isRefresh = "refresh_token".equals(form.queryParameter("grant_type"));
        boolean isKnown = isRefresh ? refreshToken.equals(form.queryParameter("refresh_token"))
                : "code".equals(form.queryParameter("code")) && form.queryParameter("code_verifier") != null;
        if (!isKnown || !origin().equals(form.queryParameter("resource"))) {
            return json("{'error':'invalid_grant'}").setResponseCode(400);
        }
        issued++;
        accessToken = "access-" + issued;
        refreshToken = "refresh-" + issued;
        return json("{'access_token':'" + accessToken + "','refresh_token':'" + refreshToken
                + "','expires_in':900}");
    }

    private MockResponse challenge(String path) {
        return new MockResponse().setResponseCode(401).addHeader("WWW-Authenticate",
                "Bearer realm=\"OAuth\", error=\"invalid_token\", resource_metadata=\"" + origin()
                        + "/.well-known/cloudflare-access-protected-resource" + path + "\"");
    }

    private MockResponse file(RecordedRequest request) {
        if (redirectTo != null) {
            return new MockResponse().setResponseCode(302).addHeader("Location", redirectTo);
        }
        if (requiresBasicAuth) {
            return new MockResponse().setResponseCode(401).addHeader("WWW-Authenticate", "Basic realm=\"feed\"");
        }
        String range = request.getHeader("Range");
        if (range == null) {
            return new MockResponse().setBody(FILE);
        }
        int start = Integer.parseInt(range.substring("bytes=".length(), range.length() - 1));
        return new MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes " + start + "-" + (FILE.length() - 1) + "/" + FILE.length())
                .setBody(FILE.substring(start));
    }

    private static MockResponse json(String body) {
        return new MockResponse().setBody(body.replace('\'', '"'));
    }
}
