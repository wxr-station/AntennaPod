package de.danoeh.antennapod.ui.screen.access;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.net.common.access.AccessAuth;
import de.danoeh.antennapod.net.download.serviceinterface.FeedUpdateManager;
import de.danoeh.antennapod.ui.common.ThemeSwitcher;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class AccessSignInActivity extends AppCompatActivity {
    private static final String TAG = "AccessSignInActivity";
    private static final String EXTRA_ORIGIN = "origin";
    private static final String EXTRA_REFRESH = "refresh";
    private static final String STATE_BROWSER_OPEN = "browserOpen";
    private static final String EXTRA_CUSTOM_TABS_SESSION = "android.support.customtabs.extra.SESSION";

    private String origin;
    private boolean refreshAfterwards;
    private boolean isBrowserOpen;

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String origin, boolean refreshAfterwards) {
        return new Intent(context, AccessSignInActivity.class)
                .putExtra(EXTRA_ORIGIN, origin)
                .putExtra(EXTRA_REFRESH, refreshAfterwards);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(ThemeSwitcher.getTranslucentTheme(this));
        super.onCreate(savedInstanceState);
        FrameLayout layout = new FrameLayout(this);
        layout.addView(new ProgressBar(this), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(layout);
        if (savedInstanceState == null) {
            handleIntent(getIntent());
        } else {
            origin = savedInstanceState.getString(EXTRA_ORIGIN);
            refreshAfterwards = savedInstanceState.getBoolean(EXTRA_REFRESH);
            isBrowserOpen = savedInstanceState.getBoolean(STATE_BROWSER_OPEN);
            if (!isBrowserOpen) {
                finish();
            }
        }
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isBrowserOpen) {
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(EXTRA_ORIGIN, origin);
        outState.putBoolean(EXTRA_REFRESH, refreshAfterwards);
        outState.putBoolean(STATE_BROWSER_OPEN, isBrowserOpen);
    }

    private void handleIntent(Intent intent) {
        isBrowserOpen = false;
        if (intent.getData() != null) {
            finishSignIn(intent.getData());
        } else if (intent.hasExtra(EXTRA_ORIGIN)) {
            origin = intent.getStringExtra(EXTRA_ORIGIN);
            refreshAfterwards = intent.getBooleanExtra(EXTRA_REFRESH, false);
            startSignIn();
        } else {
            finish();
        }
    }

    private void startSignIn() {
        Single.fromCallable(() -> AccessAuth.getInstance().startSignIn(
                        origin, getString(R.string.app_name), getRedirectUri()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::openBrowser, this::onFailed);
    }

    private void openBrowser(String url) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Bundle customTab = new Bundle();
        customTab.putBinder(EXTRA_CUSTOM_TABS_SESSION, null);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtras(customTab));
            isBrowserOpen = true;
        } catch (ActivityNotFoundException e) {
            onFailed(e);
        }
    }

    private void finishSignIn(Uri redirect) {
        Context context = getApplicationContext();
        Maybe.fromCallable(() -> AccessAuth.getInstance().finishSignIn(redirect, getRedirectUri()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(signedInOrigin -> {
                    AccessSignInNotifier.cancel(context, signedInOrigin);
                    if (refreshAfterwards) {
                        FeedUpdateManager.getInstance().runOnce(context);
                    }
                    finish();
                }, this::onFailed, () -> onFailed(null));
    }

    private void onFailed(@Nullable Throwable error) {
        Log.e(TAG, "Sign-in failed: " + (error == null ? "declined" : error.getClass().getSimpleName()));
        if (origin != null) {
            Toast.makeText(getApplicationContext(), getString(R.string.access_sign_in_failed,
                    Uri.parse(origin).getAuthority()), Toast.LENGTH_LONG).show();
        }
        finish();
    }

    private String getRedirectUri() {
        return getPackageName() + ":/oauth/callback";
    }
}
