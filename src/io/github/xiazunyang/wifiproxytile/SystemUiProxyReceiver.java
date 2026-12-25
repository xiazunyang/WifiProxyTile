package io.github.xiazunyang.wifiproxytile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ProxyInfo;
import android.net.Uri;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs inside SystemUI. It exposes three authenticated commands to the module app:
 * query the current saved proxy, clear it (capturing the old value), and set a
 * remembered value again.
 *
 * <p>The privilege comes solely from SystemUI's UID, which already holds
 * {@code NETWORK_SETTINGS} and {@code CHANGE_WIFI_STATE}. One framework
 * {@code @SystemApi} method is invoked reflectively so the live connection's
 * proxy is updated without a Wi-Fi reconnect.</p>
 */
public final class SystemUiProxyReceiver extends BroadcastReceiver {
    private static final String TAG = "WifiProxyTile";

    private final Context context;

    public SystemUiProxyReceiver(Context context) {
        Context app = context.getApplicationContext();
        this.context = app == null ? context : app;
    }

    @Override
    public void onReceive(Context receiverContext, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!ProxyProtocol.ACTION_QUERY.equals(action)
                && !ProxyProtocol.ACTION_SET.equals(action)
                && !ProxyProtocol.ACTION_CLEAR.equals(action)) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 34) {
            String sender = getSentFromPackage();
            if (sender != null && !ProxyProtocol.MODULE_PACKAGE.equals(sender)) {
                Log.w(TAG, "ignored command from " + sender);
                return;
            }
        }

        final String raw = intent.getStringExtra(ProxyProtocol.EXTRA_REQUEST);
        if (ProxyProtocol.ACTION_QUERY.equals(action)) {
            deliver(dispatch(action, raw));
            return;
        }

        // WifiManager.save() only posts the config update to the Wi-Fi thread.
        // Keep the ordered broadcast open while we wait for the new proxy to
        // become visible, otherwise the reply can still carry the old state.
        final String command = action;
        final BroadcastReceiver.PendingResult pendingResult = goAsync();
        new Thread(() -> {
            JSONObject response = dispatch(command, raw);
            pendingResult.setResultCode(1);
            pendingResult.setResultData(response.toString());
            pendingResult.finish();
        }, "WifiProxyTile-command").start();
    }

    private void deliver(JSONObject response) {
        setResultCode(1);
        setResultData(response.toString());
    }

    private JSONObject dispatch(String action, String raw) {
        try {
            JSONObject request = raw == null ? new JSONObject() : new JSONObject(raw);
            if (ProxyProtocol.ACTION_QUERY.equals(action)) {
                return query();
            }
            if (ProxyProtocol.ACTION_SET.equals(action)) {
                return setProxy(request);
            }
            return clearProxy(request);
        } catch (SecurityException e) {
            Log.e(TAG, "Wi-Fi permission denied inside SystemUI", e);
            return ProxyProtocol.error(ProxyProtocol.ERROR_PERMISSION_DENIED,
                    e.getMessage());
        } catch (Throwable t) {
            Log.e(TAG, "proxy command failed", t);
            return ProxyProtocol.error(ProxyProtocol.ERROR_INTERNAL,
                    t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private JSONObject query() throws JSONException {
        WifiManager wifiManager = context.getSystemService(WifiManager.class);
        if (wifiManager == null) {
            return stateResponse(ProxyState.disconnected(), null);
        }
        WifiInfo info = wifiManager.getConnectionInfo();
        if (info == null || info.getNetworkId() < 0) {
            return stateResponse(ProxyState.disconnected(), null);
        }
        WifiConfiguration config = findNetwork(wifiManager, info.getNetworkId());
        if (config == null) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_CONFIG_NOT_FOUND,
                    "connected network id " + info.getNetworkId() + " is not saved");
        }
        ProxyState state = stateFrom(config);
        return stateResponse(state, null);
    }

    private JSONObject setProxy(JSONObject request) throws JSONException {
        ProxyConfig wanted = ProxyConfig.fromJson(request.optJSONObject("proxy"));
        if (!wanted.isValid()) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_INVALID_PROXY,
                    "proxy must be a valid static proxy or PAC URL");
        }
        WifiManager wifiManager = context.getSystemService(WifiManager.class);
        if (wifiManager == null) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_UPDATE_FAILED,
                    "WifiManager is unavailable");
        }
        WifiConfiguration config;
        try {
            config = requireCurrentNetwork(wifiManager, request);
        } catch (WifiChangedException e) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_WIFI_CHANGED, e.getMessage());
        }
        ProxyInfo proxyInfo;
        try {
            proxyInfo = toProxyInfo(wanted);
        } catch (IllegalArgumentException e) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_INVALID_PROXY, e.getMessage());
        }
        if (proxyInfo == null || !proxyInfo.isValid()) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_INVALID_PROXY,
                    "android rejected the proxy configuration");
        }
        config.setHttpProxy(proxyInfo);
        if (!commit(wifiManager, config, wanted)) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_UPDATE_FAILED,
                    "the proxy change was not published in time");
        }
        ProxyState state = reloadState(wifiManager, config);
        Log.i(TAG, "enabled proxy for " + state.ssid + ": " + wanted.summary());
        return stateResponse(state, null);
    }

    private JSONObject clearProxy(JSONObject request) throws JSONException {
        WifiManager wifiManager = context.getSystemService(WifiManager.class);
        if (wifiManager == null) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_UPDATE_FAILED,
                    "WifiManager is unavailable");
        }
        WifiConfiguration config;
        try {
            config = requireCurrentNetwork(wifiManager, request);
        } catch (WifiChangedException e) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_WIFI_CHANGED, e.getMessage());
        }
        ProxyConfig captured = proxyFrom(config.getHttpProxy());
        if (captured.isNone()) {
            return stateResponse(stateFrom(config), null);
        }
        config.setHttpProxy(null);
        if (!commit(wifiManager, config, ProxyConfig.none())) {
            return ProxyProtocol.error(ProxyProtocol.ERROR_UPDATE_FAILED,
                    "the proxy change was not published in time");
        }
        ProxyState state = reloadState(wifiManager, config);
        Log.i(TAG, "disabled proxy for " + state.ssid + ", captured " + captured.summary());
        return stateResponse(state, captured);
    }

    private WifiConfiguration requireCurrentNetwork(WifiManager wifiManager, JSONObject request)
            throws WifiChangedException {
        String expectedSsid = request.optString("ssid", "");
        int expectedNetworkId = request.optInt("networkId", -1);
        WifiInfo info = wifiManager.getConnectionInfo();
        if (info == null || info.getNetworkId() < 0) {
            throw new WifiChangedException("Wi-Fi is no longer connected");
        }
        int networkId = info.getNetworkId();
        if (expectedNetworkId >= 0 && expectedNetworkId != networkId) {
            throw new WifiChangedException("connected network id changed");
        }
        WifiConfiguration config = findNetwork(wifiManager, networkId);
        if (config == null) {
            throw new WifiChangedException("current network is not saved");
        }
        String currentSsid = ProxyProtocol.normalizeSsid(config.SSID);
        if (currentSsid == null || !currentSsid.equals(expectedSsid)) {
            throw new WifiChangedException("connected SSID changed");
        }
        return config;
    }

    /**
     * Uses the framework's system-only {@code WifiManager.save(config, listener)} path.
     * Unlike {@code updateNetwork()}, that path also tells the connected ClientModeImpl
     * to call {@code IpClient.setHttpProxy(...)} when the proxy changed, so the live
     * network is updated immediately without a Wi-Fi reconnect. The method is
     * {@code @SystemApi}, which is why it is invoked reflectively.
     */
    private boolean commit(WifiManager wifiManager, WifiConfiguration config,
            ProxyConfig expected) {
        long startedAt = SystemClock.uptimeMillis();
        try {
            Class<?> listenerClass = Class.forName("android.net.wifi.WifiManager$ActionListener");
            Method save = WifiManager.class.getMethod(
                    "save", WifiConfiguration.class, listenerClass);
            save.invoke(wifiManager, config, null);
            Log.i(TAG, "proxy config saved through WifiManager.save for network "
                    + config.networkId);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            Log.e(TAG, "WifiManager.save failed for network " + config.networkId, cause);
            if (!fallbackUpdate(wifiManager, config)) {
                return false;
            }
        } catch (Throwable t) {
            Log.w(TAG, "WifiManager.save is unavailable, falling back to updateNetwork", t);
            if (!fallbackUpdate(wifiManager, config)) {
                return false;
            }
        }
        if (!waitForProxy(wifiManager, config.networkId, expected)) {
            Log.e(TAG, "proxy change for network " + config.networkId
                    + " was not visible within the timeout");
            return false;
        }
        Log.i(TAG, "proxy change for network " + config.networkId
                + " visible after " + (SystemClock.uptimeMillis() - startedAt) + "ms");
        return true;
    }

    /**
     * {@code save()} posts the actual config update to the Wi-Fi thread and returns
     * immediately. Poll until that update is visible so the broadcast reply carries
     * the real new state (and the tile/activity cannot get stuck on the old one).
     */
    private boolean waitForProxy(WifiManager wifiManager, int networkId,
            ProxyConfig expected) {
        long deadline = SystemClock.uptimeMillis() + 1500;
        while (true) {
            WifiConfiguration current = findNetwork(wifiManager, networkId);
            if (current != null
                    && proxyFrom(current.getHttpProxy()).sameAs(expected)) {
                return true;
            }
            if (SystemClock.uptimeMillis() >= deadline) {
                return false;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /**
     * Keeps the setting usable on ROMs whose hidden-API policy hides save(). The saved
     * network is still updated; the live network picks it up on its next connection.
     */
    private boolean fallbackUpdate(WifiManager wifiManager, WifiConfiguration config) {
        int result = wifiManager.updateNetwork(config);
        if (result < 0) {
            Log.e(TAG, "updateNetwork failed for network " + config.networkId + ": " + result);
            return false;
        }
        Log.w(TAG, "proxy persisted with updateNetwork for network " + config.networkId
                + "; live update may need a reconnect");
        return true;
    }

    private ProxyState reloadState(WifiManager wifiManager, WifiConfiguration fallback)
            throws JSONException {
        WifiConfiguration fresh = findNetwork(wifiManager, fallback.networkId);
        return stateFrom(fresh == null ? fallback : fresh);
    }

    private WifiConfiguration findNetwork(WifiManager wifiManager, int networkId) {
        List<WifiConfiguration> networks = wifiManager.getConfiguredNetworks();
        if (networks == null) {
            return null;
        }
        for (WifiConfiguration network : networks) {
            if (network.networkId == networkId) {
                return network;
            }
        }
        return null;
    }

    private static ProxyState stateFrom(WifiConfiguration config) throws JSONException {
        String ssid = ProxyProtocol.normalizeSsid(config.SSID);
        if (ssid == null) {
            throw new JSONException("current network has no SSID");
        }
        return new ProxyState(true, ssid, config.networkId,
                proxyFrom(config.getHttpProxy()));
    }

    private static ProxyConfig proxyFrom(ProxyInfo proxyInfo) {
        if (proxyInfo == null) {
            return ProxyConfig.none();
        }
        Uri pacUri = proxyInfo.getPacFileUrl();
        if (pacUri != null && !Uri.EMPTY.equals(pacUri)) {
            return ProxyConfig.pacProxy(pacUri.toString());
        }
        String host = proxyInfo.getHost();
        int port = proxyInfo.getPort();
        if (host == null || host.isEmpty() || port < 1 || port > 65535) {
            return ProxyConfig.none();
        }
        List<String> exclusions = new ArrayList<>();
        String[] raw = proxyInfo.getExclusionList();
        if (raw != null) {
            for (String item : raw) {
                if (item != null && !item.isEmpty()) {
                    exclusions.add(item);
                }
            }
        }
        return ProxyConfig.staticProxy(host, port, exclusions);
    }

    private static ProxyInfo toProxyInfo(ProxyConfig config) {
        if (config.type == ProxyConfig.TYPE_STATIC) {
            return ProxyInfo.buildDirectProxy(config.host, config.port, config.exclusions);
        }
        if (config.type == ProxyConfig.TYPE_PAC) {
            return ProxyInfo.buildPacProxy(Uri.parse(config.pacUrl));
        }
        return null;
    }

    private static JSONObject stateResponse(ProxyState state, ProxyConfig captured)
            throws JSONException {
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("state", state.toJson());
        if (captured != null) {
            response.put("captured", captured.toJson());
        }
        return response;
    }

    private static final class WifiChangedException extends Exception {
        WifiChangedException(String message) {
            super(message);
        }
    }
}
