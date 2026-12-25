package de.danoeh.antennapod.playback.service.internal;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import de.danoeh.antennapod.net.common.AntennapodHttpClient;
import de.danoeh.antennapod.net.common.access.AccessAuth;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@UnstableApi
class AccessDataSourceFactory implements DataSource.Factory {
    private final DataSource.Factory defaultFactory;
    private final OkHttpDataSource.Factory accessFactory;

    AccessDataSourceFactory(@NonNull DataSource.Factory defaultFactory, @Nullable String authHeader) {
        this.defaultFactory = defaultFactory;
        this.accessFactory = new OkHttpDataSource.Factory(
                AntennapodHttpClient.getHttpClient().newBuilder().cache(null).build());
        if (authHeader != null) {
            accessFactory.setDefaultRequestProperties(Collections.singletonMap("Authorization", authHeader));
        }
    }

    @NonNull
    @Override
    public DataSource createDataSource() {
        return new AccessDataSource(defaultFactory.createDataSource(), accessFactory.createDataSource());
    }

    private static class AccessDataSource implements DataSource {
        private final DataSource defaultSource;
        private final DataSource accessSource;
        private DataSource current;

        AccessDataSource(DataSource defaultSource, DataSource accessSource) {
            this.defaultSource = defaultSource;
            this.accessSource = accessSource;
            this.current = defaultSource;
        }

        @Override
        public void addTransferListener(@NonNull TransferListener transferListener) {
            defaultSource.addTransferListener(transferListener);
            accessSource.addTransferListener(transferListener);
        }

        @Override
        public long open(@NonNull DataSpec dataSpec) throws IOException {
            AccessAuth accessAuth = AccessAuth.getInstance();
            current = accessAuth != null && accessAuth.isBehindAccess(dataSpec.uri.toString())
                    ? accessSource : defaultSource;
            return current.open(dataSpec);
        }

        @Override
        public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
            return current.read(buffer, offset, length);
        }

        @Nullable
        @Override
        public Uri getUri() {
            return current.getUri();
        }

        @NonNull
        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return current.getResponseHeaders();
        }

        @Override
        public void close() throws IOException {
            current.close();
        }
    }
}
