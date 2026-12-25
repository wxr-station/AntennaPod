package de.danoeh.antennapod.ui.screen.playback.video;

import android.app.PictureInPictureParams;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.Rational;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.DeviceInfo;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.Util;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.databinding.Media3VideoPlayerActivityBinding;
import de.danoeh.antennapod.event.FeedItemEvent;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.playback.cast.CastEnabledActivity;
import de.danoeh.antennapod.playback.service.Media3PlaybackService;
import de.danoeh.antennapod.playback.service.PlaybackController;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import de.danoeh.antennapod.ui.appstartintent.ListenOnly;
import de.danoeh.antennapod.ui.appstartintent.MainActivityStarter;
import de.danoeh.antennapod.ui.chapters.ChapterUtils;
import de.danoeh.antennapod.ui.common.IntentUtils;
import de.danoeh.antennapod.ui.common.ThemeSwitcher;
import de.danoeh.antennapod.ui.episodeslist.FeedItemMenuHandler;
import de.danoeh.antennapod.ui.screen.chapter.ChaptersFragment;
import de.danoeh.antennapod.ui.screen.playback.SleepTimerDialog;
import de.danoeh.antennapod.ui.screen.playback.TranscriptDialogFragment;
import de.danoeh.antennapod.ui.screen.playback.VariableSpeedDialog;
import de.danoeh.antennapod.ui.screen.playback.PlaybackControlsDialog;
import de.danoeh.antennapod.ui.share.ShareDialog;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import org.apache.commons.lang3.StringUtils;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class Media3VideoPlayerActivity extends CastEnabledActivity implements Toolbar.OnMenuItemClickListener {
    private static final String TAG = "M3VideoPlayerActivity";
    private Media3VideoPlayerActivityBinding viewBinding;
    private MediaController mediaController;
    private ListenableFuture<MediaController> controllerFuture;
    private FeedMedia currentMedia;
    private Disposable mediaLoadDisposable;
    private final OnBackPressedCallback leaveFullScreenCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            rotation.toggle();
        }
    };
    private FullScreenRotation rotation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setTheme(ThemeSwitcher.getNoTitleTheme(this));
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this, SystemBarStyle.dark(Color.TRANSPARENT));
        viewBinding = Media3VideoPlayerActivityBinding.inflate(getLayoutInflater());
        setContentView(viewBinding.getRoot());

        rotation = new FullScreenRotation(this);
        viewBinding.playerView.setUseController(false);
        setupControlsView();
        setupInsets();
        setupPictureInPicture();
        getOnBackPressedDispatcher().addCallback(this, leaveFullScreenCallback);
        applyLayout();
    }

    private void setupControlsView() {
        Toolbar toolbar = viewBinding.controlsView.getToolbar();
        requestCastButton(toolbar);
        toolbar.inflateMenu(R.menu.wxr_video_player);
        toolbar.setOnMenuItemClickListener(this);
        toolbar.setNavigationOnClickListener(v -> {
            Intent intent = new Intent(Media3VideoPlayerActivity.this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            finish();
        });
        toolbar.getMenu().findItem(R.id.picture_in_picture_item).setVisible(
                PictureInPictureUtil.supportsPictureInPicture(this));

        VideoPlayerControlsView.ControlsListener listener = new VideoPlayerControlsView.ControlsListener() {
            @Override
            public void onPlayPause() {
                PlaybackController.bindToMedia3Service(Media3VideoPlayerActivity.this, controller -> {
                    if (controller.isPlaying()) {
                        controller.pause();
                    } else {
                        controller.play();
                    }
                });
            }

            @Override
            public void onRewind() {
                PlaybackController.bindToMedia3Service(Media3VideoPlayerActivity.this, MediaController::seekBack);
            }

            @Override
            public void onFastForward() {
                PlaybackController.bindToMedia3Service(Media3VideoPlayerActivity.this, MediaController::seekForward);
            }

            @Override
            public void onSeek(int positionMs) {
                PlaybackController.bindToMedia3Service(Media3VideoPlayerActivity.this,
                        controller -> controller.seekTo(positionMs));
            }

            @Override
            public void onToggleFullScreen() {
                rotation.toggle();
            }
        };
        viewBinding.controlsView.setListener(listener);
        viewBinding.uprightPlayer.setListener(listener);
        viewBinding.uprightPlayer.getButtons().setup(getSupportFragmentManager());
        viewBinding.uprightPlayer.getButtons().getModePill().setOnClickListener(v -> switchToListening());

        viewBinding.videoFrame.setOnTouchListener((v, event) -> {
            viewBinding.controlsView.handleTouchEvent(event, PictureInPictureUtil.isInPictureInPictureMode(this));
            return true;
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(viewBinding.getRoot(), (v, insets) -> {
            boolean upright = viewBinding.uprightPlayer.getVisibility() == View.VISIBLE;
            Insets bars = upright ? insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()) : Insets.NONE;
            v.setPadding(bars.left, bars.top, bars.right, 0);
            viewBinding.uprightPlayer.setPadding(0, 0, 0, bars.bottom);
            return upright ? WindowInsetsCompat.CONSUMED : insets;
        });
    }

    private void applyLayout() {
        boolean inPictureInPicture = PictureInPictureUtil.isInPictureInPictureMode(this);
        boolean sideways = rotation.isSideways();
        boolean upright = !sideways && !inPictureInPicture;
        viewBinding.uprightPlayer.setVisibility(upright ? View.VISIBLE : View.GONE);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        viewBinding.videoFrame.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                upright ? screenWidth * 9 / 16 : LinearLayout.LayoutParams.MATCH_PARENT));
        if (!inPictureInPicture) {
            viewBinding.controlsView.setSideways(sideways);
            viewBinding.controlsView.getToolbar().getMenu().findItem(R.id.playback_speed).setVisible(sideways);
            viewBinding.controlsView.getToolbar().getMenu().findItem(R.id.set_sleeptimer_item).setVisible(sideways);
        }
        leaveFullScreenCallback.setEnabled(sideways && !inPictureInPicture);

        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), viewBinding.getRoot());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (sideways) {
            bars.hide(WindowInsetsCompat.Type.systemBars());
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars());
        }
        ViewCompat.requestApplyInsets(viewBinding.getRoot());
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyLayout();
    }

    private void switchToListening() {
        ListenOnly.setActive(this, true);
        new MainActivityStarter(this).withOpenPlayer().start();
        finish();
    }

    private void setupPictureInPicture() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }

        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
        Rational aspectRatio = new Rational(16, 9);

        if (mediaController != null) {
            int videoWidth = mediaController.getVideoSize().width;
            int videoHeight = mediaController.getVideoSize().height;
            if (videoWidth * 10 > videoHeight * 5 && videoWidth * 10 < videoHeight * 23) {
                aspectRatio = new Rational(videoWidth, videoHeight);
            }
        }
        builder.setAspectRatio(aspectRatio);
        builder.setActions(PictureInPictureActions.create(this, Util.shouldShowPlayButton(mediaController)));

        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(true);
            Rect bounds = new Rect();
            if (viewBinding.playerView.getGlobalVisibleRect(bounds)) {
                builder.setSourceRectHint(bounds);
            }
        }

        setPictureInPictureParams(builder.build());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            setupPictureInPicture();
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!isFinishing()) {
            startPictureInPicture();
        }
    }

    private void startPictureInPicture() {
        if (Build.VERSION.SDK_INT >= 26
                && PictureInPictureUtil.supportsPictureInPicture(this)
                && !PictureInPictureUtil.isInPictureInPictureMode(this)) {
            viewBinding.controlsView.hideControls(false);
            enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
                                              @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            viewBinding.controlsView.hideControls(false);
        }
        applyLayout();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ListenOnly.setActive(this, false);
        EventBus.getDefault().register(this);
        SessionToken sessionToken = new SessionToken(this,
                new ComponentName(this, Media3PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, sessionToken).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                mediaController = controllerFuture.get();
                viewBinding.playerView.setPlayer(mediaController);
                setupPictureInPicture();
                setupMedia3Listeners();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Error getting media controller", e);
            }
        }, MoreExecutors.directExecutor());
    }

    @Override
    protected void onStop() {
        super.onStop();
        EventBus.getDefault().unregister(this);
        if (mediaLoadDisposable != null) {
            mediaLoadDisposable.dispose();
        }
        viewBinding.playerView.setPlayer(null);
        if (mediaController != null) {
            mediaController.release();
            mediaController = null;
        }
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
            controllerFuture = null;
        }
        viewBinding.controlsView.cancelAutoHide();
    }

    @Override
    protected void onResume() {
        super.onResume();
        rotation.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        rotation.disable();
    }

    private void updatePlayButton() {
        boolean showPlay = Util.shouldShowPlayButton(mediaController);
        viewBinding.controlsView.setPlayButtonShowsPlay(showPlay);
        viewBinding.uprightPlayer.setPlayButtonShowsPlay(showPlay);
        boolean buffering = mediaController != null && mediaController.getPlaybackState() == Player.STATE_BUFFERING;
        viewBinding.controlsView.setProgressBarVisibility(buffering ? View.VISIBLE : View.INVISIBLE);
        viewBinding.uprightPlayer.setBuffering(buffering);
        setupPictureInPicture();
    }

    private void setupMedia3Listeners() {
        if (mediaController == null) {
            return;
        }
        if (mediaController.getDeviceInfo().playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) {
            switchToListening();
            return;
        }
        mediaController.addListener(new Player.Listener() {
            @Override
            public void onDeviceInfoChanged(@NonNull DeviceInfo deviceInfo) {
                if (deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) {
                    switchToListening();
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                updatePlayButton();
                if (isPlaying) {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } else {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
                loadMediaInfo();
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                updatePlayButton();
            }

            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                updatePlayButton();
            }

            @Override
            public void onVideoSizeChanged(@NonNull VideoSize videoSize) {
                setupPictureInPicture();
            }
        });
        updatePlayButton();
        loadMediaInfo();
    }

    private void loadMediaInfo() {
        loadMediaInfo(false);
    }

    private void loadMediaInfo(boolean includingChapters) {
        if (mediaLoadDisposable != null) {
            mediaLoadDisposable.dispose();
        }
        final FeedMedia previousMedia = currentMedia;
        mediaLoadDisposable = Maybe.fromCallable(() -> {
            FeedMedia media = DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId());
            if (media != null && previousMedia != null && previousMedia.getId() == media.getId()) {
                media.setChapters(previousMedia.getChapters());
            }
            if (media != null && includingChapters) {
                ChapterUtils.loadChapters(media, this, false);
            }
            return media;
        })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(media -> {
                    currentMedia = media;
                    FeedItemMenuHandler.onPrepareMenu(viewBinding.controlsView.getToolbar().getMenu(),
                             Collections.singletonList(currentMedia.getItem()));
                    viewBinding.controlsView.getToolbar().getMenu().findItem(R.id.player_show_chapters)
                            .setVisible(media.getChapters() != null && !media.getChapters().isEmpty());
                    viewBinding.controlsView.setMedia(media);
                    viewBinding.uprightPlayer.setMedia(media);
                    if (media.getChapters() == null && !includingChapters) {
                        loadMediaInfo(true);
                    }
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    @Override
    public boolean onMenuItemClick(MenuItem item) {
        if (item.getItemId() == R.id.player_switch_to_audio_only) {
            switchToListening();
            return true;
        } else if (item.getItemId() == R.id.picture_in_picture_item) {
            startPictureInPicture();
            return true;
        } else if (item.getItemId() == R.id.player_show_chapters) {
            new ChaptersFragment().show(getSupportFragmentManager(), ChaptersFragment.TAG);
            return true;
        } else if (item.getItemId() == R.id.transcript_item) {
            new TranscriptDialogFragment().show(getSupportFragmentManager(), TranscriptDialogFragment.TAG);
            return true;
        } else if (item.getItemId() == R.id.set_sleeptimer_item) {
            new SleepTimerDialog().show(getSupportFragmentManager(), "SleepTimerDialog");
            return true;
        } else if (item.getItemId() == R.id.audio_controls) {
            PlaybackControlsDialog dialog = PlaybackControlsDialog.newInstance();
            dialog.show(getSupportFragmentManager(), "playback_controls");
            return true;
        } else if (item.getItemId() == R.id.playback_speed) {
            new VariableSpeedDialog().show(getSupportFragmentManager(), null);
            return true;
        }

        if (currentMedia == null) {
            return false;
        }

        if (item.getItemId() == R.id.add_to_favorites_item) {
            DBWriter.addFavoriteItems(Collections.singletonList(currentMedia.getItem()));
        } else if (item.getItemId() == R.id.remove_from_favorites_item) {
            DBWriter.removeFavoriteItems(Collections.singletonList(currentMedia.getItem()));
        } else if (item.getItemId() == R.id.open_feed_item) {
            new MainActivityStarter(this).withOpenFeed(currentMedia.getItem().getFeedId())
                    .withClearTop().start();
        } else if (item.getItemId() == R.id.visit_website_item) {
            IntentUtils.openInBrowser(this, getWebsiteLinkWithFallback(currentMedia));
        } else if (item.getItemId() == R.id.share_item) {
            ShareDialog.newInstance(currentMedia.getItem()).show(getSupportFragmentManager(), "ShareDialog");
        } else {
            return false;
        }
        return true;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void itemChanged(FeedItemEvent event) {
        if (currentMedia != null && FeedItemEvent.indexOfItemWithId(event.items, currentMedia.getItemId()) != -1) {
            loadMediaInfo();
        }
    }

    private static String getWebsiteLinkWithFallback(FeedMedia media) {
        if (media == null) {
            return null;
        } else if (StringUtils.isNotBlank(media.getWebsiteLink())) {
            return media.getWebsiteLink();
        } else  {
            return media.getItem().getFeed().getLink();
        }
    }
}
