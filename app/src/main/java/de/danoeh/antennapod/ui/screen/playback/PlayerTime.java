package de.danoeh.antennapod.ui.screen.playback;

import android.text.format.DateUtils;
import de.danoeh.antennapod.model.feed.Chapter;

import java.util.List;

public class PlayerTime {
    private PlayerTime() {
    }

    public static String format(long milliseconds) {
        String time = DateUtils.formatElapsedTime(Math.max(0, milliseconds) / 1000);
        return time.length() == 5 && time.startsWith("0") ? time.substring(1) : time;
    }

    public static float[] getChapterDividers(List<Chapter> chapters, int duration) {
        if (chapters == null || chapters.isEmpty() || duration <= 0) {
            return null;
        }
        float[] dividers = new float[chapters.size()];
        for (int i = 0; i < dividers.length; i++) {
            dividers[i] = chapters.get(i).getStart() / (float) duration;
        }
        return dividers;
    }

    public static String getChapterTitle(List<Chapter> chapters, int position) {
        int index = Chapter.getAfterPosition(chapters, position);
        return index >= 0 ? chapters.get(index).getTitle() : null;
    }
}
