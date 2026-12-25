package de.danoeh.antennapod.ui.screen.playback;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import com.google.android.material.button.MaterialButton;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.databinding.WxrPlayerButtonsBinding;
import de.danoeh.antennapod.event.playback.SleepTimerUpdatedEvent;
import de.danoeh.antennapod.storage.preferences.SleepTimerPreferences;
import de.danoeh.antennapod.storage.preferences.SleepTimerType;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.text.DecimalFormat;
import java.text.NumberFormat;

public class PlayerButtonsView extends LinearLayout {
    private final WxrPlayerButtonsBinding binding;

    public PlayerButtonsView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        inflate(context, R.layout.wxr_player_buttons, this);
        binding = WxrPlayerButtonsBinding.bind(this);
        applyConfiguration(getResources().getConfiguration());
    }

    public void setup(FragmentManager fragmentManager) {
        binding.speedPill.setOnClickListener(v -> new VariableSpeedDialog().show(fragmentManager, null));
        binding.sleepPill.setOnClickListener(v -> new SleepTimerDialog().show(fragmentManager, "SleepTimerDialog"));
    }

    public WxrPlayerButtonsBinding getBinding() {
        return binding;
    }

    public MaterialButton getModePill() {
        return binding.modePill;
    }

    public void setModePillVisible(boolean visible) {
        binding.modePill.setVisibility(visible ? VISIBLE : GONE);
        binding.modeSpace.setVisibility(visible ? VISIBLE : GONE);
    }

    public void setSpeed(float speed) {
        binding.speedPill.setText(new DecimalFormat("0.0#").format(speed) + "×");
        binding.speedPill.setContentDescription(getContext().getString(R.string.playback_speed)
                + " " + binding.speedPill.getText());
    }

    public void updateSkipSeconds() {
        binding.txtvRev.setText(NumberFormat.getInstance().format(UserPreferences.getRewindSecs()));
        binding.txtvFF.setText(NumberFormat.getInstance().format(UserPreferences.getFastForwardSecs()));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSkipSeconds();
        EventBus.getDefault().register(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        EventBus.getDefault().unregister(this);
        super.onDetachedFromWindow();
    }

    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    public void onSleepTimerUpdated(SleepTimerUpdatedEvent event) {
        if (event.isCancelled() || event.isOver()) {
            binding.sleepPill.setText(R.string.wxr_sleep);
        } else if (SleepTimerPreferences.getSleepTimerType() == SleepTimerType.EPISODES) {
            int episodes = (int) event.getDisplayTimeLeft();
            binding.sleepPill.setText(getResources().getQuantityString(R.plurals.num_episodes, episodes, episodes));
        } else {
            binding.sleepPill.setText(PlayerTime.format(event.getDisplayTimeLeft()));
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyConfiguration(newConfig);
    }

    private void applyConfiguration(Configuration configuration) {
        boolean sideways = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        setOrientation(sideways ? HORIZONTAL : VERTICAL);
        setGravity(sideways ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        int skipSize = getResources().getDimensionPixelSize(R.dimen.wxr_skip_button_size);
        setSize(binding.rewindHolder, skipSize);
        setSize(binding.fastForwardHolder, skipSize);
        setSize(binding.playHolder, getResources().getDimensionPixelSize(R.dimen.wxr_play_button_size));
        binding.butPlay.setBackgroundResource(R.drawable.wxr_bg_play_button);
        setWeight(binding.playerControl, sideways);
        setWeight(binding.pills, sideways);
        ((MarginLayoutParams) binding.pills.getLayoutParams()).topMargin =
                sideways ? 0 : (int) (20 * getResources().getDisplayMetrics().density);
    }

    private static void setSize(View view, int size) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = size;
        params.height = size;
        view.setLayoutParams(params);
    }

    private static void setWeight(View view, boolean shareWidth) {
        LayoutParams params = (LayoutParams) view.getLayoutParams();
        params.width = shareWidth ? 0 : LayoutParams.MATCH_PARENT;
        params.weight = shareWidth ? 1 : 0;
        view.setLayoutParams(params);
    }
}
