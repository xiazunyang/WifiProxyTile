package io.github.xiazunyang.wifiproxytile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One Wi-Fi network's HTTP proxy configuration.
 *
 * <p>The numeric types intentionally mirror the two modes exposed by Android's
 * {@code WifiConfiguration} proxy settings: a static host/port and a PAC URL.</p>
 */
public final class ProxyConfig {
    public static final int TYPE_NONE = 0;
    public static final int TYPE_STATIC = 1;
    public static final int TYPE_PAC = 2;

    public final int type;
    public final String host;
    public final int port;
    public final List<String> exclusions;
    public final String pacUrl;

    public ProxyConfig(int type, String host, int port, List<String> exclusions, String pacUrl) {
        this.type = type;
        this.host = host == null ? "" : host;
        this.port = port;
        this.exclusions = exclusions == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(exclusions));
        this.pacUrl = pacUrl == null ? "" : pacUrl;
    }

    public static ProxyConfig none() {
        return new ProxyConfig(TYPE_NONE, "", 0, Collections.emptyList(), "");
    }

    public static ProxyConfig staticProxy(String host, int port, List<String> exclusions) {
        return new ProxyConfig(TYPE_STATIC, host, port, exclusions, "");
    }

    public static ProxyConfig pacProxy(String pacUrl) {
        return new ProxyConfig(TYPE_PAC, "", 0, Collections.emptyList(), pacUrl);
    }

    public static ProxyConfig fromJson(JSONObject object) throws JSONException {
        if (object == null) {
            return none();
        }
        int type = object.optInt("type", TYPE_NONE);
        String host = object.optString("host", "");
        int port = object.optInt("port", 0);
        String pacUrl = object.optString("pacUrl", "");
        List<String> exclusions = new ArrayList<>();
        JSONArray array = object.optJSONArray("exclusions");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "");
                if (!value.isEmpty()) {
                    exclusions.add(value);
                }
            }
        }
        if (type != TYPE_STATIC && type != TYPE_PAC) {
            type = TYPE_NONE;
        }
        return new ProxyConfig(type, host, port, exclusions, pacUrl);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject object = new JSONObject();
        object.put("type", type);
        object.put("host", host);
        object.put("port", port);
        JSONArray array = new JSONArray();
        for (String exclusion : exclusions) {
            array.put(exclusion);
        }
        object.put("exclusions", array);
        object.put("pacUrl", pacUrl);
        return object;
    }

    public boolean isNone() {
        return type == TYPE_NONE;
    }

    public boolean isValid() {
        if (type == TYPE_STATIC) {
            return host.trim().length() > 0 && port >= 1 && port <= 65535;
        }
        if (type == TYPE_PAC) {
            return pacUrl != null && (pacUrl.startsWith("http://") || pacUrl.startsWith("https://"));
        }
        return false;
    }

    public String summary() {
        if (type == TYPE_STATIC) {
            return host + ":" + port;
        }
        if (type == TYPE_PAC) {
            return "PAC · " + pacUrl;
        }
        return "无代理";
    }

    public String shortSummary() {
        if (type == TYPE_STATIC) {
            return host + ":" + port;
        }
        if (type == TYPE_PAC) {
            return "PAC 自动代理";
        }
        return "无代理";
    }

    public String modeLabel() {
        if (type == TYPE_STATIC) {
            return "静态代理";
        }
        if (type == TYPE_PAC) {
            return "PAC 自动代理";
        }
        return "直连";
    }

    public boolean sameAs(ProxyConfig other) {
        if (other == null || type != other.type) {
            return false;
        }
        if (type == TYPE_STATIC) {
            return port == other.port && host.equals(other.host)
                    && exclusions.equals(other.exclusions);
        }
        if (type == TYPE_PAC) {
            return pacUrl.equals(other.pacUrl);
        }
        return true;
    }

    public static List<String> parseExclusions(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        String[] parts = text.split("[,\\r\\n]+");
        for (String part : parts) {
            String value = part.trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    public static String joinExclusions(List<String> exclusions) {
        if (exclusions == null || exclusions.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String exclusion : exclusions) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(exclusion);
        }
        return builder.toString();
    }
}
