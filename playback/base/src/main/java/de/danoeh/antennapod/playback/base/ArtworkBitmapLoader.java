package de.danoeh.antennapod.playback.base;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.util.BitmapLoader;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import com.bumptech.glide.Glide;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

@UnstableApi
public class ArtworkBitmapLoader implements BitmapLoader {
    private static final ListeningExecutorService EXECUTOR =
            MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor());
    private final Context context;
    private final int size;

    public ArtworkBitmapLoader(Context context) {
        this.context = context.getApplicationContext();
        this.size = MediaItemAdapter.getArtworkSize(context);
    }

    @Override
    public boolean supportsMimeType(@NonNull String mimeType) {
        return Util.isBitmapFactorySupportedMimeType(mimeType);
    }

    @Override
    @NonNull
    public ListenableFuture<Bitmap> decodeBitmap(@NonNull byte[] data) {
        return EXECUTOR.submit(() -> Glide.with(context).asBitmap().load(data).submit().get());
    }

    @Override
    @NonNull
    public ListenableFuture<Bitmap> loadBitmap(@NonNull Uri uri) {
        return load(uri.toString(), null);
    }

    @Override
    @Nullable
    public ListenableFuture<Bitmap> loadBitmapFromMetadata(@NonNull MediaMetadata metadata) {
        if (metadata.artworkData != null) {
            return decodeBitmap(metadata.artworkData);
        } else if (metadata.artworkUri != null) {
            return load(metadata.artworkUri.toString(), metadata.extras != null
                    ? metadata.extras.getString(MediaItemAdapter.KEY_FALLBACK_ARTWORK) : null);
        }
        return null;
    }

    private ListenableFuture<Bitmap> load(String location, @Nullable String fallback) {
        return EXECUTOR.submit(() -> {
            try {
                return Glide.with(context).asBitmap().load(location).submit(size, size).get();
            } catch (ExecutionException e) {
                if (fallback == null) {
                    throw e;
                }
                return Glide.with(context).asBitmap().load(fallback).submit(size, size).get();
            }
        });
    }
}
