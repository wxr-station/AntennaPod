package de.danoeh.antennapod.ui.screen.playback.video;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.provider.Settings;
import android.view.OrientationEventListener;

public class FullScreenRotation extends OrientationEventListener {
    private final Activity activity;
    private boolean waitForSideways;

    public FullScreenRotation(Activity activity) {
        super(activity);
        this.activity = activity;
    }

    public boolean isSideways() {
        return activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    public void toggle() {
        waitForSideways = !isSideways();
        activity.setRequestedOrientation(waitForSideways
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        resume();
    }

    public void resume() {
        if (activity.getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            enable();
        }
    }

    @Override
    public void onOrientationChanged(int degrees) {
        if (degrees == ORIENTATION_UNKNOWN) {
            return;
        }
        boolean heldSideways = Math.abs(degrees - 90) < 30 || Math.abs(degrees - 270) < 30;
        boolean heldUpright = degrees < 30 || degrees > 330;
        boolean autoRotate = Settings.System.getInt(activity.getContentResolver(),
                Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        if (autoRotate && (waitForSideways ? heldSideways : heldUpright)) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            disable();
        }
    }
}
