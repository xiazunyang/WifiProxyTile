package io.github.xiazunyang.wifiproxytile;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * Quick Settings tile. All privileged work is delegated to the SystemUI worker.
 */
public final class ProxyTileService extends TileService {
    private boolean listening;
    private boolean busy;
    private boolean moduleMissing;
    private int operation;
    private ProxyState lastState;
    private String actionError;

    @Override
    public void onStartListening() {
        super.onStartListening();
        listening = true;
        if (!busy) {
            refresh();
        }
    }

    @Override
    public void onStopListening() {
        listening = false;
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (busy) {
            return;
        }
        busy = true;
        final int seq = ++operation;
        actionError = null;
        renderBusy();
        ProxyToggle.toggle(this, new ProxyToggle.Callback() {
            @Override
            public void onStateChanged(ProxyState state, String message) {
                if (seq != operation) {
                    return;
                }
                busy = false;
                moduleMissing = false;
                actionError = null;
                lastState = state;
                renderState(state);
                toast(message);
            }

            @Override
            public void onNeedsConfig(ProxyState state) {
                if (seq != operation) {
                    return;
                }
                busy = false;
                moduleMissing = false;
                actionError = null;
                lastState = state;
                renderState(state);
                toast("还没有为「" + state.ssid + "」保存代理配置");
                openMainActivity(state.ssid);
            }

            @Override
            public void onNeedsWifi(ProxyState state) {
                if (seq != operation) {
                    return;
                }
                busy = false;
                moduleMissing = false;
                actionError = null;
                lastState = state;
                renderState(state);
                toast("请先连接 Wi-Fi");
            }

            @Override
            public void onError(String code, String message, ProxyState state) {
                if (seq != operation) {
                    return;
                }
                busy = false;
                if (ProxyProtocol.ERROR_MODULE_UNAVAILABLE.equals(code)
                        || ProxyProtocol.ERROR_PERMISSION_DENIED.equals(code)) {
                    actionError = null;
                    moduleMissing = true;
                    if (state != null) {
                        lastState = state;
                    }
                    renderModuleMissing();
                    openMainActivity(state == null ? null : state.ssid);
                    return;
                }
                actionError = shortError(code);
                if (state != null) {
                    lastState = state;
                }
                renderState(lastState);
            }
        });
    }

    private void refresh() {
        final int seq = ++operation;
        actionError = null;
        if (lastState == null) {
            renderLoading();
        }
        ProxyClient.query(this, new ProxyClient.StateCallback() {
            @Override
            public void onResult(ProxyState state) {
                if (seq != operation || busy) {
                    return;
                }
                moduleMissing = false;
                actionError = null;
                lastState = state;
                renderState(state);
            }

            @Override
            public void onError(String code, String message) {
                if (seq != operation || busy) {
                    return;
                }
                if (ProxyProtocol.ERROR_MODULE_UNAVAILABLE.equals(code)
                        || ProxyProtocol.ERROR_PERMISSION_DENIED.equals(code)) {
                    moduleMissing = true;
                    renderModuleMissing();
                } else {
                    actionError = shortError(code);
                    renderState(lastState);
                }
            }
        });
    }

    private void renderState(ProxyState state) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        applyCommonTileProperties(tile);
        if (state == null || !state.connected) {
            tile.setState(Tile.STATE_INACTIVE);
            setSubtitle(tile, actionError == null ? "未连接 Wi-Fi" : actionError);
            setDescription(tile, actionError == null
                    ? "Wi-Fi 代理，未连接 Wi-Fi"
                    : "Wi-Fi 代理，" + actionError + "，点击查看");
        } else if (state.active()) {
            tile.setState(Tile.STATE_ACTIVE);
            if (actionError != null) {
                setSubtitle(tile, actionError);
                setDescription(tile, "Wi-Fi 代理已开启，" + actionError + "，点击重试");
            } else {
                setSubtitle(tile, "已开启 · " + state.ssid + " · "
                        + state.proxy.shortSummary());
                setDescription(tile, "Wi-Fi 代理已开启，" + state.ssid + "，"
                        + state.proxy.summary());
            }
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            if (actionError != null) {
                setSubtitle(tile, actionError);
                setDescription(tile, "Wi-Fi 代理已关闭，" + actionError + "，点击重试");
                tile.updateTile();
                return;
            }
            ProxyConfig saved = ProxyStore.get(this, state.ssid);
            if (saved != null) {
                setSubtitle(tile, "已关闭 · " + state.ssid + " · 点击开启");
                setDescription(tile, "Wi-Fi 代理已关闭，" + state.ssid
                        + "，点击恢复 " + saved.summary());
            } else {
                setSubtitle(tile, "已关闭 · " + state.ssid + " · 点击配置");
                setDescription(tile, "Wi-Fi 代理已关闭，" + state.ssid
                        + "，尚未保存代理配置，点击配置");
            }
        }
        tile.updateTile();
    }

    private void renderLoading() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        applyCommonTileProperties(tile);
        tile.setState(Tile.STATE_INACTIVE);
        setSubtitle(tile, "正在读取…");
        setDescription(tile, "Wi-Fi 代理，正在读取状态");
        tile.updateTile();
    }

    private void renderBusy() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean active = lastState != null && lastState.connected && lastState.active();
        applyCommonTileProperties(tile);
        if (lastState != null && lastState.connected) {
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            setSubtitle(tile, "处理中…");
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            setSubtitle(tile, "处理中…");
        }
        setDescription(tile, "Wi-Fi 代理，处理中");
        tile.updateTile();
    }

    private void renderModuleMissing() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        applyCommonTileProperties(tile);
        tile.setState(Tile.STATE_INACTIVE);
        setSubtitle(tile, moduleMissing ? "模块未运行 · 点击查看" : "无法读取状态");
        setDescription(tile, "Wi-Fi 代理模块未运行，点击查看");
        tile.updateTile();
    }

    private static String shortError(String code) {
        if (ProxyProtocol.ERROR_WIFI_CHANGED.equals(code)) {
            return "Wi-Fi 已变化，点击重试";
        }
        if (ProxyProtocol.ERROR_INVALID_PROXY.equals(code)) {
            return "配置无效，点击查看";
        }
        if (ProxyProtocol.ERROR_UPDATE_FAILED.equals(code)) {
            return "修改失败，点击查看";
        }
        if (ProxyProtocol.ERROR_NOT_CONNECTED.equals(code)) {
            return "未连接 Wi-Fi";
        }
        if (ProxyProtocol.ERROR_CONFIG_NOT_FOUND.equals(code)) {
            return "读取失败，点击重试";
        }
        return "操作失败，点击重试";
    }

    private void applyCommonTileProperties(Tile tile) {
        tile.setLabel(getString(R.string.tile_label));
        // The globe is opaque white in both states, matching the other Quick
        // Settings tiles. On/off is conveyed by the system's blue/gray tile
        // background, not by a custom dimmed icon color.
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_tile_globe));
    }

    private static void setSubtitle(Tile tile, String text) {
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(text);
        }
    }

    private static void setDescription(Tile tile, String text) {
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setContentDescription(text);
        }
    }

    private void openMainActivity(String ssid) {
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (ssid != null) {
            intent.putExtra(MainActivity.EXTRA_FOCUS_SSID, ssid);
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this, 0, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (Throwable t) {
            try {
                startActivity(intent);
            } catch (Throwable ignored) {
                toast("无法打开设置界面");
            }
        }
    }

    private void toast(String text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show();
    }
}
