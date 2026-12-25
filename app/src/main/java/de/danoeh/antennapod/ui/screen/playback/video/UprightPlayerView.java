package de.danoeh.antennapod.ui.screen.playback.video;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.tabs.TabLayout;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.databinding.WxrPlayerButtonsBinding;
import de.danoeh.antennapod.databinding.WxrUprightPlayerBinding;
import de.danoeh.antennapod.event.playback.PlaybackPositionEvent;
import de.danoeh.antennapod.event.playback.SpeedChangedEvent;
import de.danoeh.antennapod.model.feed.Chapter;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.common.DateFormatter;
import de.danoeh.antennapod.ui.episodes.PlaybackSpeedUtils;
import de.danoeh.antennapod.ui.episodes.TimeSpeedConverter;
import de.danoeh.antennapod.ui.screen.feed.preferences.SkipPreferenceDialog;
import de.danoeh.antennapod.ui.screen.playback.PlayerButtonsView;
import de.danoeh.antennapod.ui.screen.playback.PlayerTime;
import org.apache.commons.lang3.StringUtils;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.Collections;
import java.util.List;

public class UprightPlayerView extends LinearLayout implements SeekBar.OnSeekBarChangeListener {
    private final WxrUprightPlayerBinding binding;
    private final WxrPlayerButtonsBinding buttons;
    private final ChapterLinesAdapter chapterAdapter;
    private VideoPlayerControlsView.ControlsListener listener;
    private List<Chapter> chapters = Collections.emptyList();
    private long mediaId = -1;
    private int position;
    private int duration;
    private float speed = 1.0f;
    private boolean seeking = false;

    public UprightPlayerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        inflate(context, R.layout.wxr_upright_player, this);
        binding = WxrUprightPlayerBinding.bind(this);
        buttons = binding.buttons.getBinding();
        chapterAdapter = new ChapterLinesAdapter(chapter -> listener.onSeek((int) chapter.getStart()));
        binding.chapterList.setLayoutManager(new LinearLayoutManager(context));
        binding.chapterList.setAdapter(chapterAdapter);
        binding.seekBar.setOnSeekBarChangeListener(this);
        binding.timeRow.txtvLength.setOnClickListener(v -> {
            UserPreferences.setShowRemainTimeSetting(!UserPreferences.shouldShowRemainingTime());
            updatePosition(position, duration);
        });
        binding.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                updateTabContent();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
        buttons.butRev.setOnLongClickListener(v -> {
            SkipPreferenceDialog.showSkipPreference(getContext(),
                    SkipPreferenceDialog.SkipDirection.SKIP_REWIND, buttons.txtvRev);
            return true;
        });
        buttons.butFF.setOnLongClickListener(v -> {
            SkipPreferenceDialog.showSkipPreference(getContext(),
                    SkipPreferenceDialog.SkipDirection.SKIP_FORWARD, buttons.txtvFF);
            return true;
        });
        showChapters(false);
    }

    public void setListener(VideoPlayerControlsView.ControlsListener listener) {
        this.listener = listener;
        buttons.butRev.setOnClickListener(v -> listener.onRewind());
        buttons.butPlay.setOnClickListener(v -> listener.onPlayPause());
        buttons.butFF.setOnClickListener(v -> listener.onFastForward());
    }

    public PlayerButtonsView getButtons() {
        return binding.buttons;
    }

    public void setPlayButtonShowsPlay(boolean showPlay) {
        buttons.butPlay.setIsShowPlay(showPlay);
    }

    public void setBuffering(boolean buffering) {
        buttons.progLoading.setVisibility(buffering ? View.VISIBLE : View.GONE);
    }

    public void setMedia(FeedMedia media) {
        binding.titleLabel.setText(media.getEpisodeTitle());
        binding.podcastLabel.setText(getContext().getString(R.string.wxr_podcast_and_date,
                StringUtils.stripToEmpty(media.getFeedTitle()),
                DateFormatter.formatAbbrev(getContext(), media.getPubDate())));
        speed = PlaybackSpeedUtils.getCurrentPlaybackSpeed(media);
        binding.buttons.setSpeed(speed);
        List<Chapter> newChapters = media.getChapters() != null
                ? media.getChapters() : Collections.emptyList();
        if (mediaId != media.getId() || chapters.size() != newChapters.size()) {
            boolean hadChapters = mediaId == media.getId() && !chapters.isEmpty();
            mediaId = media.getId();
            chapters = newChapters;
            chapterAdapter.setChapters(chapters);
            if (hadChapters != !chapters.isEmpty()) {
                showChapters(!chapters.isEmpty());
            }
        }
        binding.seekBar.setDividerPos(PlayerTime.getChapterDividers(chapters, media.getDuration()));
        updatePosition(media.getPosition(), media.getDuration());
    }

    private void showChapters(boolean show) {
        binding.tabs.getTabAt(0).view.setVisibility(show ? View.VISIBLE : View.GONE);
        binding.tabs.selectTab(binding.tabs.getTabAt(show ? 0 : 1));
        updateTabContent();
    }

    private void updateTabContent() {
        boolean chaptersSelected = binding.tabs.getSelectedTabPosition() == 0;
        binding.chapterList.setVisibility(chaptersSelected ? View.VISIBLE : View.GONE);
        binding.notes.setVisibility(chaptersSelected ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        EventBus.getDefault().register(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        EventBus.getDefault().unregister(this);
        super.onDetachedFromWindow();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEventMainThread(PlaybackPositionEvent event) {
        updatePosition(event.getPosition(), event.getDuration());
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEventMainThread(SpeedChangedEvent event) {
        speed = event.getNewSpeed();
        binding.buttons.setSpeed(speed);
        updatePosition(position, duration);
    }

    private void updatePosition(int newPosition, int newDuration) {
        position = newPosition;
        duration = newDuration;
        if (seeking || position < 0 || duration <= 0) {
            return;
        }
        binding.seekBar.setProgress((int) ((long) position * binding.seekBar.getMax() / duration));
        showTime(position);
        int chapter = Chapter.getAfterPosition(chapters, position);
        if (chapterAdapter.setCurrent(chapter)) {
            binding.chapterList.scrollToPosition(chapter);
        }
    }

    private void showTime(int time) {
        TimeSpeedConverter converter = new TimeSpeedConverter(speed);
        binding.timeRow.txtvPosition.setText(PlayerTime.format(converter.convert(time)));
        binding.timeRow.txtvChapter.setText(PlayerTime.getChapterTitle(chapters, time));
        binding.timeRow.txtvLength.setText(UserPreferences.shouldShowRemainingTime()
                ? "−" + PlayerTime.format(converter.convert(duration - time))
                : PlayerTime.format(converter.convert(duration)));
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        if (fromUser && duration > 0) {
            showTime(getSeekPosition(seekBar));
        }
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {
        seeking = true;
    }

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
        seeking = false;
        if (duration > 0) {
            listener.onSeek(getSeekPosition(seekBar));
        }
    }

    private int getSeekPosition(SeekBar seekBar) {
        return (int) ((long) seekBar.getProgress() * duration / seekBar.getMax());
    }
}
