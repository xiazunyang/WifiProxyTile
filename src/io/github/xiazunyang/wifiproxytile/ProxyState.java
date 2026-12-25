package io.github.xiazunyang.wifiproxytile;

import org.json.JSONException;
import org.json.JSONObject;

/** The current Wi-Fi network and its current system proxy, as reported by SystemUI. */
public final class ProxyState {
    public final boolean connected;
    public final String ssid;
    public final int networkId;
    public final ProxyConfig proxy;

    public ProxyState(boolean connected, String ssid, int networkId, ProxyConfig proxy) {
        this.connected = connected;
        this.ssid = ssid;
        this.networkId = networkId;
        this.proxy = proxy == null ? ProxyConfig.none() : proxy;
    }

    public static ProxyState disconnected() {
        return new ProxyState(false, null, -1, ProxyConfig.none());
    }

    public boolean active() {
        return connected && !proxy.isNone();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject object = new JSONObject();
        object.put("connected", connected);
        object.put("ssid", ssid == null ? "" : ssid);
        object.put("networkId", networkId);
        object.put("proxy", proxy.toJson());
        return object;
    }

    public static ProxyState fromJson(JSONObject object) throws JSONException {
        if (object == null) {
            return disconnected();
        }
        boolean connected = object.optBoolean("connected", false);
        String ssid = object.optString("ssid", "");
        int networkId = object.optInt("networkId", -1);
        ProxyConfig proxy = ProxyConfig.fromJson(object.optJSONObject("proxy"));
        if (!connected || ssid.isEmpty()) {
            return disconnected();
        }
        return new ProxyState(true, ssid, networkId, proxy);
    }
}
