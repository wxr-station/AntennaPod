package de.danoeh.antennapod.ui.screen.playback.video;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.util.Consumer;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.databinding.WxrChapterLineBinding;
import de.danoeh.antennapod.model.feed.Chapter;
import de.danoeh.antennapod.ui.common.ThemeUtils;
import de.danoeh.antennapod.ui.screen.playback.PlayerTime;

import java.util.Collections;
import java.util.List;

public class ChapterLinesAdapter extends RecyclerView.Adapter<ChapterLinesAdapter.ChapterLineHolder> {
    private final Consumer<Chapter> clickListener;
    private List<Chapter> chapters = Collections.emptyList();
    private int current = -1;

    public ChapterLinesAdapter(Consumer<Chapter> clickListener) {
        this.clickListener = clickListener;
    }

    public void setChapters(List<Chapter> chapters) {
        this.chapters = chapters;
        current = -1;
        notifyDataSetChanged();
    }

    public boolean setCurrent(int index) {
        if (index == current) {
            return false;
        }
        int previous = current;
        current = index;
        if (previous >= 0) {
            notifyItemChanged(previous);
        }
        if (index >= 0) {
            notifyItemChanged(index);
        }
        return index >= 0;
    }

    @NonNull
    @Override
    public ChapterLineHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ChapterLineHolder(WxrChapterLineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ChapterLineHolder holder, int position) {
        Chapter chapter = chapters.get(position);
        boolean isCurrent = position == current;
        holder.binding.startLabel.setText(PlayerTime.format(chapter.getStart()));
        holder.binding.titleLabel.setText(chapter.getTitle());
        holder.binding.startLabel.setTextColor(ThemeUtils.getColorFromAttr(holder.itemView.getContext(),
                isCurrent ? R.attr.colorPrimary : android.R.attr.textColorSecondary));
        holder.binding.titleLabel.setTextColor(ThemeUtils.getColorFromAttr(holder.itemView.getContext(),
                isCurrent ? R.attr.colorPrimary : android.R.attr.textColorPrimary));
        Typeface typeface = isCurrent ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        holder.binding.startLabel.setTypeface(typeface);
        holder.binding.titleLabel.setTypeface(typeface);
        holder.itemView.setOnClickListener(v -> clickListener.accept(chapter));
    }

    @Override
    public int getItemCount() {
        return chapters.size();
    }

    public static class ChapterLineHolder extends RecyclerView.ViewHolder {
        final WxrChapterLineBinding binding;

        public ChapterLineHolder(WxrChapterLineBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
