package de.danoeh.antennapod.net.common.access;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import de.danoeh.antennapod.model.download.DownloadRequest;
import de.danoeh.antennapod.model.feed.Feed;
import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AccessAuth {
    private static final String TAG = "AccessAuth";
    private static final String HEADER_TOKEN = "cf-access-token";
    private static final long REFRESH_EARLY_MS = 60_000;

    private static volatile AccessAuth instance;

    private final AccessStore store;
    private final AccessOAuth oauth;
    private final Map<String, String> signInNeeded = new ConcurrentHashMap<>();
    private volatile Listener listener;

    public interface Listener {
        void onSignInNeeded(@NonNull String origin);
    }

    AccessAuth(@NonNull AccessStore store, @NonNull AccessOAuth oauth) {
        this.store = store;
        this.oauth = oauth;
    }

    public static void init(@NonNull Context context, @NonNull Listener listener) {
        AccessAuth auth = new AccessAuth(new AccessStore(
                new File(context.getNoBackupFilesDir(), "access"), new KeystoreAccessKey()), new AccessOAuth());
        auth.setListener(listener);
        instance = auth;
    }

    @Nullable
    public static AccessAuth getInstance() {
        return instance;
    }

    void setListener(@NonNull Listener listener) {
        this.listener = listener;
    }

    public void protect(@NonNull OkHttpClient.Builder builder) {
        builder.addInterceptor(new SessionInterceptor());
        builder.addNetworkInterceptor(new TokenInterceptor());
    }

    @Nullable
    public String getSignInOrigin(@NonNull String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        return parsed == null ? null : signInNeeded.get(origin(parsed));
    }

    public boolean isBehindAccess(@NonNull String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        return parsed != null && (getGrant(parsed) != null || signInNeeded.containsKey(origin(parsed)));
    }

    public boolean shouldNotify(@NonNull String origin) {
        try {
            return !store.isNotified(origin);
        } catch (IOException e) {
            return false;
        }
    }

    public void setNotified(@NonNull String origin) {
        try {
            store.setNotified(origin);
        } catch (IOException e) {
            Log.e(TAG, "Unable to store the notification state");
        }
    }

    @NonNull
    public String startSignIn(@NonNull String origin, @NonNull String clientName, @NonNull String redirectUri)
            throws IOException {
        PendingSignIn pending = new PendingSignIn(origin, oauth.register(origin, clientName, redirectUri),
                AccessOAuth.newCodeVerifier(), AccessOAuth.randomToken(16));
        String url = oauth.authorizationUrl(pending, redirectUri);
        store.setPending(pending);
        return url;
    }

    @Nullable
    public String finishSignIn(@NonNull Uri redirect, @NonNull String redirectUri) throws IOException {
        PendingSignIn pending = store.getPending();
        if (pending == null || !redirect.isHierarchical()
                || !TextUtils.equals(redirect.getQueryParameter("state"), pending.state)) {
            return null;
        }
        store.setPending(null);
        String code = redirect.getQueryParameter("code");
        AccessGrant grant = code == null ? null : oauth.exchange(pending, code, redirectUri);
        if (grant == null) {
            return null;
        }
        synchronized (this) {
            store.setGrant(pending.origin, grant);
        }
        clearSignInNeeded(pending.origin);
        return pending.origin;
    }

    @Nullable
    private AccessGrant getGrant(HttpUrl url) {
        if (!url.isHttps()) {
            return null;
        }
        try {
            return store.getGrant(origin(url));
        } catch (IOException e) {
            Log.e(TAG, "Unable to read the login");
            return null;
        }
    }

    private void refreshExpired(HttpUrl url) {
        AccessGrant grant = getGrant(url);
        if (grant == null || System.currentTimeMillis() < grant.expiresAt - REFRESH_EARLY_MS) {
            return;
        }
        try {
            refresh(origin(url), grant.accessToken);
        } catch (IOException e) {
            Log.d(TAG, "Unable to refresh early: " + e.getClass().getSimpleName());
        }
    }

    private synchronized boolean refresh(String origin, @Nullable String refusedToken) throws IOException {
        AccessGrant grant = store.getGrant(origin);
        if (grant == null) {
            return false;
        }
        if (!grant.accessToken.equals(refusedToken)) {
            return true;
        }
        AccessGrant refreshed = grant.refreshToken == null
                ? null : oauth.refresh(origin, grant.clientId, grant.refreshToken);
        if (refreshed == null) {
            Log.d(TAG, "Access wants a new sign-in");
            store.removeGrant(origin);
            return false;
        }
        store.setGrant(origin, refreshed);
        return true;
    }

    private void clearSignInNeeded(String origin) {
        signInNeeded.values().removeAll(Collections.singleton(origin));
    }

    private void requireSignIn(Request request, String origin) {
        signInNeeded.put(origin(request.url()), origin);
        signInNeeded.put(origin, origin);
        Listener currentListener = listener;
        if (currentListener != null && !isNewSubscription(request)) {
            currentListener.onSignInNeeded(origin);
        }
    }

    private static boolean isNewSubscription(Request request) {
        return request.tag() instanceof DownloadRequest
                && ((DownloadRequest) request.tag()).getFeedfileType() == Feed.FEEDFILETYPE_FEED
                && ((DownloadRequest) request.tag()).getFeedfileId() == 0;
    }

    @NonNull
    static String origin(@NonNull HttpUrl url) {
        boolean isDefaultPort = url.port() == HttpUrl.defaultPort(url.scheme());
        String host = url.host().contains(":") ? "[" + url.host() + "]" : url.host();
        return url.scheme() + "://" + host + (isDefaultPort ? "" : ":" + url.port());
    }

    private static boolean isChallenge(Response response) {
        if (response.code() != HttpURLConnection.HTTP_UNAUTHORIZED || !response.request().url().isHttps()) {
            return false;
        }
        for (String challenge : response.headers("WWW-Authenticate")) {
            if (challenge.toLowerCase(Locale.ROOT).startsWith("bearer") && challenge.contains("resource_metadata")) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static String sentToken(Response response) {
        return response.networkResponse() == null ? null : response.networkResponse().request().header(HEADER_TOKEN);
    }

    private class TokenInterceptor implements Interceptor {
        @NonNull
        @Override
        public Response intercept(@NonNull Chain chain) throws IOException {
            Request request = chain.request();
            AccessGrant grant = getGrant(request.url());
            if (grant == null) {
                return chain.proceed(request);
            }
            return chain.proceed(request.newBuilder().header(HEADER_TOKEN, grant.accessToken).build());
        }
    }

    private class SessionInterceptor implements Interceptor {
        @NonNull
        @Override
        public Response intercept(@NonNull Chain chain) throws IOException {
            Request request = chain.request();
            if (!request.cacheControl().onlyIfCached()) {
                refreshExpired(request.url());
            }
            Response response = chain.proceed(request);
            if (isChallenge(response)) {
                boolean refreshed;
                try {
                    refreshed = refresh(origin(response.request().url()), sentToken(response));
                } catch (IOException e) {
                    response.close();
                    throw e;
                }
                if (refreshed) {
                    response.close();
                    response = chain.proceed(request);
                }
            }
            if (isChallenge(response)) {
                requireSignIn(request, origin(response.request().url()));
            } else if (response.networkResponse() != null) {
                clearSignInNeeded(origin(response.request().url()));
            }
            return response;
        }
    }
}
