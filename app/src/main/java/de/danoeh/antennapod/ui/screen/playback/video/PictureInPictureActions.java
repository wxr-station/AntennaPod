package de.danoeh.antennapod.ui.screen.playback.video;

import android.app.RemoteAction;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.media3.common.Player;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.appstartintent.MediaButtonStarter;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;

@RequiresApi(26)
class PictureInPictureActions {
    private static final int ICON_SIZE_DP = 48;

    private PictureInPictureActions() {
    }

    static List<RemoteAction> create(Context context, boolean showPlay) {
        return Arrays.asList(
                createAction(context, R.drawable.wxr_skip_back, UserPreferences.getRewindSecs(),
                        R.string.rewind_label, Player.COMMAND_SEEK_BACK),
                createAction(context, showPlay ? R.drawable.wxr_play : R.drawable.wxr_pause, 0,
                        showPlay ? R.string.play_label : R.string.pause_label, Player.COMMAND_PLAY_PAUSE),
                createAction(context, R.drawable.wxr_skip_forward, UserPreferences.getFastForwardSecs(),
                        R.string.fast_forward_label, Player.COMMAND_SEEK_FORWARD));
    }

    private static RemoteAction createAction(Context context, @DrawableRes int icon, int seconds,
                                             @StringRes int label, @Player.Command int command) {
        String title = context.getString(label);
        return new RemoteAction(createIcon(context, icon, seconds), title, title,
                MediaButtonStarter.createPendingIntent(context, command));
    }

    @NonNull
    private static Icon createIcon(Context context, @DrawableRes int icon, int seconds) {
        int size = (int) (ICON_SIZE_DP * context.getResources().getDisplayMetrics().density);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Drawable drawable = AppCompatResources.getDrawable(context, icon).mutate();
        drawable.setTint(Color.WHITE);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(canvas);
        if (seconds > 0) {
            String text = NumberFormat.getInstance().format(seconds);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(size * (text.length() > 2 ? 0.22f : 0.3f));
            float middle = size * 13 / 24f;
            canvas.drawText(text, size / 2f, middle - (paint.ascent() + paint.descent()) / 2, paint);
        }
        return Icon.createWithBitmap(bitmap);
    }
}
