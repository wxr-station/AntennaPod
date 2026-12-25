package de.danoeh.antennapod.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class WidePictureFrame extends FrameLayout {
    private static final float MAX_SCREEN_SHARE = 0.6f;

    public WidePictureFrame(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * MAX_SCREEN_SHARE);
        int height = Math.min(MeasureSpec.getSize(widthMeasureSpec) * 9 / 16, maxHeight);
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }
}
