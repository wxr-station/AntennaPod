package de.danoeh.antennapod.net.common.access;

import android.text.TextUtils;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import de.danoeh.antennapod.net.common.AntennapodHttpClient;
import okhttp3.CookieJar;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

class AccessOAuth {
    private static final List<String> REFUSALS =
            Arrays.asList("invalid_grant", "invalid_client", "unauthorized_client");
    private static final long DEFAULT_LIFETIME_SECONDS = 900;

    private final Map<String, Endpoints> endpoints = new ConcurrentHashMap<>();

    @NonNull
    OkHttpClient baseClient() {
        return AntennapodHttpClient.getHttpClient();
    }

    @NonNull
    String register(String origin, String clientName, String redirectUri) throws IOException {
        JSONObject registration;
        try {
            registration = new JSONObject()
                    .put("client_name", clientName)
                    .put("client_uri", origin)
                    .put("redirect_uris", new JSONArray().put(redirectUri))
                    .put("token_endpoint_auth_method", "none")
                    .put("grant_types", new JSONArray().put("authorization_code").put("refresh_token"))
                    .put("response_types", new JSONArray().put("code"))
                    .put("resource", origin);
        } catch (JSONException e) {
            throw new IOException(e);
        }
        RequestBody body = RequestBody.create(registration.toString(), MediaType.get("application/json"));
        return required(read(new Request.Builder().url(endpoints(origin).registration).post(body).build()),
                "client_id");
    }

    @NonNull
    String authorizationUrl(PendingSignIn pending, String redirectUri) throws IOException {
        return endpoints(pending.origin).authorization.newBuilder()
                .addQueryParameter("response_type", "code")
                .addQueryParameter("client_id", pending.clientId)
                .addQueryParameter("redirect_uri", redirectUri)
                .addQueryParameter("code_challenge", codeChallenge(pending.verifier))
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("state", pending.state)
                .addQueryParameter("resource", pending.origin)
                .build()
                .toString();
    }

    @Nullable
    AccessGrant exchange(PendingSignIn pending, String code, String redirectUri) throws IOException {
        return token(pending.origin, pending.clientId, null, new FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("code_verifier", pending.verifier)
                .add("redirect_uri", redirectUri));
    }

    @Nullable
    AccessGrant refresh(String origin, String clientId, String refreshToken) throws IOException {
        return token(origin, clientId, refreshToken, new FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken));
    }

    @Nullable
    private AccessGrant token(String origin, String clientId, @Nullable String refreshToken,
                              FormBody.Builder form) throws IOException {
        form.add("client_id", clientId).add("resource", origin);
        Request request = new Request.Builder().url(endpoints(origin).token).post(form.build()).build();
        try (Response response = client().newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (response.isSuccessful()) {
                JSONObject tokens = parse(body);
                long lifetime = tokens.optLong("expires_in", DEFAULT_LIFETIME_SECONDS);
                String newRefreshToken = tokens.optString("refresh_token");
                return new AccessGrant(clientId, required(tokens, "access_token"),
                        TextUtils.isEmpty(newRefreshToken) ? refreshToken : newRefreshToken,
                        System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(lifetime));
            }
            if ((response.code() == HttpURLConnection.HTTP_BAD_REQUEST
                    || response.code() == HttpURLConnection.HTTP_UNAUTHORIZED)
                    && REFUSALS.contains(parse(body).optString("error"))) {
                return null;
            }
            throw new IOException("Access answered with HTTP " + response.code());
        }
    }

    private Endpoints endpoints(String origin) throws IOException {
        Endpoints known = endpoints.get(origin);
        if (known != null) {
            return known;
        }
        JSONObject resource = read(new Request.Builder()
                .url(httpsUrl(origin + "/.well-known/oauth-protected-resource")).build());
        JSONArray servers = resource.optJSONArray("authorization_servers");
        String issuer = servers == null ? "" : servers.optString(0);
        if (issuer.endsWith("/")) {
            issuer = issuer.substring(0, issuer.length() - 1);
        }
        JSONObject metadata = read(new Request.Builder()
                .url(httpsUrl(issuer + "/.well-known/oauth-authorization-server")).build());
        String registration = metadata.optString("registration_endpoint");
        Endpoints found = new Endpoints(
                httpsUrl(required(metadata, "authorization_endpoint")),
                httpsUrl(required(metadata, "token_endpoint")),
                httpsUrl(TextUtils.isEmpty(registration)
                        ? issuer + "/cdn-cgi/access/oauth/registration" : registration));
        endpoints.put(origin, found);
        return found;
    }

    private JSONObject read(Request request) throws IOException {
        try (Response response = client().newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Access answered with HTTP " + response.code());
            }
            return parse(response.body().string());
        }
    }

    private OkHttpClient client() {
        OkHttpClient.Builder builder = baseClient().newBuilder();
        builder.interceptors().clear();
        builder.networkInterceptors().clear();
        return builder
                .cache(null)
                .cookieJar(CookieJar.NO_COOKIES)
                .followRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build();
    }

    private static JSONObject parse(String body) throws IOException {
        try {
            return new JSONObject(body);
        } catch (JSONException e) {
            throw new IOException("Access answered in an unexpected way");
        }
    }

    private static String required(JSONObject json, String name) throws IOException {
        String value = json.optString(name);
        if (TextUtils.isEmpty(value)) {
            throw new IOException("Access answered without " + name);
        }
        return value;
    }

    private static HttpUrl httpsUrl(String url) throws IOException {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null || !parsed.isHttps()) {
            throw new IOException("Access has no https address");
        }
        return parsed;
    }

    static String randomToken(int size) {
        byte[] bytes = new byte[size];
        new SecureRandom().nextBytes(bytes);
        return base64(bytes);
    }

    static String newCodeVerifier() {
        while (true) {
            String verifier = randomToken(32);
            if (Character.isLetterOrDigit(codeChallenge(verifier).charAt(0))) {
                return verifier;
            }
        }
    }

    static String codeChallenge(String verifier) {
        try {
            return base64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String base64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }

    private static class Endpoints {
        final HttpUrl authorization;
        final HttpUrl token;
        final HttpUrl registration;

        Endpoints(HttpUrl authorization, HttpUrl token, HttpUrl registration) {
            this.authorization = authorization;
            this.token = token;
            this.registration = registration;
        }
    }
}
