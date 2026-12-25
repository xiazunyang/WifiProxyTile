package io.github.xiazunyang.wifiproxytile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Per-SSID proxy configurations, stored only in this app's private storage. */
public final class ProxyStore {
    private static final String PREFS = "wifi_proxy_configs";
    private static final String KEY_CONFIGS = "configs";

    private ProxyStore() {
    }

    public static final class Entry {
        public final String ssid;
        public final ProxyConfig config;

        Entry(String ssid, ProxyConfig config) {
            this.ssid = ssid;
            this.config = config;
        }
    }

    private static JSONObject readAll(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_CONFIGS, null);
        if (raw == null || raw.isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(raw);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void writeAll(Context context, JSONObject all) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_CONFIGS, all.toString()).commit();
    }

    public static synchronized ProxyConfig get(Context context, String ssid) {
        if (ssid == null || ssid.isEmpty()) {
            return null;
        }
        JSONObject all = readAll(context);
        JSONObject object = all.optJSONObject(ssid);
        if (object == null) {
            return null;
        }
        try {
            ProxyConfig config = ProxyConfig.fromJson(object);
            return config.isValid() ? config : null;
        } catch (JSONException e) {
            return null;
        }
    }

    public static synchronized boolean put(Context context, String ssid, ProxyConfig config) {
        if (ssid == null || ssid.isEmpty() || config == null || !config.isValid()) {
            return false;
        }
        JSONObject all = readAll(context);
        try {
            all.put(ssid, config.toJson());
        } catch (JSONException e) {
            return false;
        }
        writeAll(context, all);
        return true;
    }

    public static synchronized boolean remove(Context context, String ssid) {
        if (ssid == null) {
            return false;
        }
        JSONObject all = readAll(context);
        if (!all.has(ssid)) {
            return false;
        }
        all.remove(ssid);
        writeAll(context, all);
        return true;
    }

    public static synchronized List<Entry> getAll(Context context) {
        JSONObject all = readAll(context);
        List<Entry> entries = new ArrayList<>();
        Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            String ssid = keys.next();
            JSONObject object = all.optJSONObject(ssid);
            if (object == null) {
                continue;
            }
            try {
                ProxyConfig config = ProxyConfig.fromJson(object);
                if (config.isValid()) {
                    entries.add(new Entry(ssid, config));
                }
            } catch (JSONException ignored) {
                // Ignore malformed entries.
            }
        }
        Collections.sort(entries, (left, right) -> left.ssid.compareToIgnoreCase(right.ssid));
        return entries;
    }
}
