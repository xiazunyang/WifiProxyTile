package io.github.xiazunyang.wifiproxytile;

import org.json.JSONException;
import org.json.JSONObject;

/** Constants shared by the module app and the SystemUI hook. */
public final class ProxyProtocol {
    public static final String MODULE_PACKAGE = "io.github.xiazunyang.wifiproxytile";
    public static final String TARGET_PACKAGE = "com.android.systemui";
    public static final String PERMISSION =
            "io.github.xiazunyang.wifiproxytile.permission.CONTROL";

    public static final String ACTION_QUERY =
            "io.github.xiazunyang.wifiproxytile.action.QUERY_STATE";
    public static final String ACTION_SET =
            "io.github.xiazunyang.wifiproxytile.action.SET_PROXY";
    public static final String ACTION_CLEAR =
            "io.github.xiazunyang.wifiproxytile.action.CLEAR_PROXY";

    public static final String EXTRA_REQUEST = "request";

    public static final String ERROR_MODULE_UNAVAILABLE = "module_unavailable";
    public static final String ERROR_PERMISSION_DENIED = "permission_denied";
    public static final String ERROR_NOT_CONNECTED = "not_connected";
    public static final String ERROR_WIFI_CHANGED = "wifi_changed";
    public static final String ERROR_CONFIG_NOT_FOUND = "config_not_found";
    public static final String ERROR_INVALID_PROXY = "invalid_proxy";
    public static final String ERROR_UPDATE_FAILED = "update_failed";
    public static final String ERROR_INTERNAL = "internal_error";

    private ProxyProtocol() {
    }

    public static JSONObject request(String ssid, int networkId) throws JSONException {
        JSONObject request = new JSONObject();
        request.put("ssid", ssid == null ? "" : ssid);
        request.put("networkId", networkId);
        return request;
    }

    public static JSONObject setRequest(ProxyState state, ProxyConfig config)
            throws JSONException {
        JSONObject request = request(state.ssid, state.networkId);
        request.put("proxy", config.toJson());
        return request;
    }

    public static JSONObject error(String code, String message) {
        JSONObject object = new JSONObject();
        try {
            object.put("ok", false);
            object.put("code", code);
            object.put("message", message == null ? "" : message);
        } catch (JSONException ignored) {
            // JSONObject.put(String, String) cannot fail for primitive values.
        }
        return object;
    }

    public static String friendlyError(String code, String message) {
        String detail = message == null ? "" : message;
        if (ERROR_MODULE_UNAVAILABLE.equals(code)) {
            return "未连接到系统界面模块。请在 Vector 中启用本模块，作用域勾选「系统界面 (com.android.systemui)」，然后重启系统界面或重启设备。";
        }
        if (ERROR_PERMISSION_DENIED.equals(code)) {
            return "系统界面没有 Wi-Fi 配置权限。" + (detail.isEmpty() ? "" : "（" + detail + "）");
        }
        if (ERROR_NOT_CONNECTED.equals(code)) {
            return "当前未连接 Wi-Fi。";
        }
        if (ERROR_WIFI_CHANGED.equals(code)) {
            return "Wi-Fi 刚刚发生变化，请重试。";
        }
        if (ERROR_CONFIG_NOT_FOUND.equals(code)) {
            return "找不到当前 Wi-Fi 的配置，请重新连接后再试。";
        }
        if (ERROR_INVALID_PROXY.equals(code)) {
            return "代理配置无效，请检查代理地址、端口或 PAC 地址。";
        }
        if (ERROR_UPDATE_FAILED.equals(code)) {
            return "修改 Wi-Fi 代理失败。" + (detail.isEmpty() ? "" : "（" + detail + "）");
        }
        if (ERROR_INTERNAL.equals(code)) {
            return "模块内部错误。" + (detail.isEmpty() ? "" : "（" + detail + "）");
        }
        return detail.isEmpty() ? "操作失败。" : detail;
    }

    public static String normalizeSsid(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw;
        if (value.length() >= 2 && value.charAt(0) == '"'
                && value.charAt(value.length() - 1) == '"') {
            value = value.substring(1, value.length() - 1);
        }
        if (value.isEmpty() || "<unknown ssid>".equals(value)) {
            return null;
        }
        return value;
    }
}
