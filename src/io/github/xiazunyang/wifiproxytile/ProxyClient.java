package io.github.xiazunyang.wifiproxytile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * App-side client for the privileged worker that runs inside SystemUI.
 *
 * <p>The app itself deliberately has no Wi-Fi configuration permission. Commands go
 * to a dynamically registered receiver in SystemUI, which already holds
 * {@code NETWORK_SETTINGS} and can change the saved per-network proxy.</p>
 */
public final class ProxyClient {
    public static final int TIMEOUT_MS = 3000;

    public interface StateCallback {
        void onResult(ProxyState state);

        void onError(String code, String message);
    }

    public interface CommandCallback {
        void onResult(ProxyState state, ProxyConfig captured);

        void onError(String code, String message);
    }

    private interface RawCallback {
        void onSuccess(JSONObject response);

        void onError(String code, String message);
    }

    private ProxyClient() {
    }

    public static void query(Context context, StateCallback callback) {
        send(context, ProxyProtocol.ACTION_QUERY, null, new RawCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                JSONObject state = response.optJSONObject("state");
                if (state == null) {
                    callback.onError(ProxyProtocol.ERROR_INTERNAL, "missing state");
                    return;
                }
                try {
                    callback.onResult(ProxyState.fromJson(state));
                } catch (JSONException e) {
                    callback.onError(ProxyProtocol.ERROR_INTERNAL, e.getMessage());
                }
            }

            @Override
            public void onError(String code, String message) {
                callback.onError(code, message);
            }
        });
    }

    public static void set(Context context, ProxyState current, ProxyConfig config,
            CommandCallback callback) {
        JSONObject request;
        try {
            request = ProxyProtocol.setRequest(current, config);
        } catch (JSONException e) {
            postError(callback, ProxyProtocol.ERROR_INTERNAL, e.getMessage());
            return;
        }
        sendCommand(context, ProxyProtocol.ACTION_SET, request, callback);
    }

    public static void clear(Context context, ProxyState current, CommandCallback callback) {
        JSONObject request;
        try {
            request = ProxyProtocol.request(current.ssid, current.networkId);
        } catch (JSONException e) {
            postError(callback, ProxyProtocol.ERROR_INTERNAL, e.getMessage());
            return;
        }
        sendCommand(context, ProxyProtocol.ACTION_CLEAR, request, callback);
    }

    private static void sendCommand(Context context, String action, JSONObject request,
            CommandCallback callback) {
        send(context, action, request, new RawCallback() {
            @Override
            public void onSuccess(JSONObject response) {
                JSONObject stateObject = response.optJSONObject("state");
                if (stateObject == null) {
                    callback.onError(ProxyProtocol.ERROR_INTERNAL, "missing state");
                    return;
                }
                try {
                    ProxyState state = ProxyState.fromJson(stateObject);
                    ProxyConfig captured = null;
                    JSONObject capturedObject = response.optJSONObject("captured");
                    if (capturedObject != null) {
                        captured = ProxyConfig.fromJson(capturedObject);
                    }
                    callback.onResult(state, captured);
                } catch (JSONException e) {
                    callback.onError(ProxyProtocol.ERROR_INTERNAL, e.getMessage());
                }
            }

            @Override
            public void onError(String code, String message) {
                callback.onError(code, message);
            }
        });
    }

    private static void postError(CommandCallback callback, String code, String message) {
        new Handler(Looper.getMainLooper()).post(() -> callback.onError(code, message));
    }

    private static void send(Context context, String action, JSONObject request,
            RawCallback callback) {
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        final Context target = app;
        final Handler handler = new Handler(Looper.getMainLooper());
        final AtomicBoolean finished = new AtomicBoolean(false);
        final BroadcastReceiver resultReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (!finished.compareAndSet(false, true)) {
                    return;
                }
                String raw = getResultData();
                if (raw == null || raw.isEmpty()) {
                    callback.onError(ProxyProtocol.ERROR_MODULE_UNAVAILABLE,
                            "no response from SystemUI");
                    return;
                }
                try {
                    JSONObject object = new JSONObject(raw);
                    if (!object.optBoolean("ok", false)) {
                        callback.onError(
                                object.optString("code", ProxyProtocol.ERROR_INTERNAL),
                                object.optString("message", ""));
                        return;
                    }
                    callback.onSuccess(object);
                } catch (JSONException e) {
                    callback.onError(ProxyProtocol.ERROR_INTERNAL,
                            "invalid response: " + e.getMessage());
                }
            }
        };
        final Runnable timeout = () -> {
            if (finished.compareAndSet(false, true)) {
                callback.onError(ProxyProtocol.ERROR_MODULE_UNAVAILABLE,
                        "request timed out");
            }
        };
        handler.post(() -> {
            try {
                Intent intent = new Intent(action).setPackage(ProxyProtocol.TARGET_PACKAGE);
                if (request != null) {
                    intent.putExtra(ProxyProtocol.EXTRA_REQUEST, request.toString());
                }
                target.sendOrderedBroadcast(intent, null, resultReceiver, handler,
                        0, null, null);
            } catch (Throwable t) {
                if (finished.compareAndSet(false, true)) {
                    callback.onError(ProxyProtocol.ERROR_MODULE_UNAVAILABLE,
                            t.getClass().getSimpleName() + ": " + t.getMessage());
                }
            }
            handler.postDelayed(timeout, TIMEOUT_MS);
        });
    }
}
