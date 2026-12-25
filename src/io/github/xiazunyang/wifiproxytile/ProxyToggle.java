package io.github.xiazunyang.wifiproxytile;

import android.content.Context;

/** Shared "off -> save, on -> restore" operation used by the tile and the activity. */
public final class ProxyToggle {
    public interface Callback {
        void onStateChanged(ProxyState state, String message);

        void onNeedsConfig(ProxyState state);

        void onNeedsWifi(ProxyState state);

        void onError(String code, String message, ProxyState state);
    }

    private ProxyToggle() {
    }

    public static void toggle(Context context, Callback callback) {
        ProxyClient.query(context, new ProxyClient.StateCallback() {
            @Override
            public void onResult(ProxyState state) {
                if (!state.connected) {
                    callback.onNeedsWifi(state);
                    return;
                }
                if (state.active()) {
                    // Persist the live configuration before clearing it. If the app
                    // process dies between the command and its reply, the value is
                    // already safe and can still be restored by the next click.
                    if (state.proxy.isValid()) {
                        ProxyStore.put(context, state.ssid, state.proxy);
                    }
                    ProxyClient.clear(context, state, new ProxyClient.CommandCallback() {
                        @Override
                        public void onResult(ProxyState newState, ProxyConfig captured) {
                            if (captured != null && captured.isValid()) {
                                ProxyStore.put(context, state.ssid, captured);
                            }
                            callback.onStateChanged(newState,
                                    "已关闭代理 · " + state.ssid);
                        }

                        @Override
                        public void onError(String code, String message) {
                            callback.onError(code, message, state);
                        }
                    });
                    return;
                }
                ProxyConfig saved = ProxyStore.get(context, state.ssid);
                if (saved == null || !saved.isValid()) {
                    callback.onNeedsConfig(state);
                    return;
                }
                ProxyClient.set(context, state, saved, new ProxyClient.CommandCallback() {
                    @Override
                    public void onResult(ProxyState newState, ProxyConfig captured) {
                        callback.onStateChanged(newState,
                                "已开启代理 · " + state.ssid + " · " + saved.summary());
                    }

                    @Override
                    public void onError(String code, String message) {
                        callback.onError(code, message, state);
                    }
                });
            }

            @Override
            public void onError(String code, String message) {
                callback.onError(code, message, null);
            }
        });
    }
}
