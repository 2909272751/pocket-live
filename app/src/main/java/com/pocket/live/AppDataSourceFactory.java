package com.pocket.live;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.TransferListener;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 按 URI scheme 选择数据源：bk:// → 设备端 BK 直连（BkDataSource）；其余 → 系统默认（http/https 等）。
 */
@UnstableApi
final class AppDataSourceFactory implements DataSource.Factory {
    interface BkSessionProvider { BkSession get(); }

    private final Context ctx;
    private final BkSessionProvider provider;

    AppDataSourceFactory(Context ctx, BkSessionProvider provider) {
        this.ctx = ctx.getApplicationContext();
        this.provider = provider;
    }

    @Override
    public DataSource createDataSource() {
        return new DataSource() {
            private DataSource active;
            private TransferListener listener;

            @Override
            public void addTransferListener(TransferListener transferListener) {
                this.listener = transferListener;
            }

            private DataSource pick(Uri uri) {
                if ("bk".equals(uri.getScheme())) {
                    BkSession s = provider.get();
                    if (s != null) return new BkDataSource(s);
                }
                return new DefaultDataSource.Factory(ctx).createDataSource();
            }

            @Override
            public long open(DataSpec dataSpec) throws IOException {
                active = pick(dataSpec.uri);
                if (listener != null) active.addTransferListener(listener);
                return active.open(dataSpec);
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                return active != null ? active.read(buffer, offset, length) : -1;
            }

            @Override
            public Uri getUri() {
                return active != null ? active.getUri() : null;
            }

            @Override
            public Map<String, List<String>> getResponseHeaders() {
                return active != null ? active.getResponseHeaders() : null;
            }

            @Override
            public void close() throws IOException {
                if (active != null) {
                    try { active.close(); } catch (IOException ignored) {}
                    active = null;
                }
            }
        };
    }
}
