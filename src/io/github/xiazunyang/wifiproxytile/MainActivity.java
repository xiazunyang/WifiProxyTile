package io.github.xiazunyang.wifiproxytile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Configuration screen and a convenient second place to toggle the current network.
 * The app never touches Wi-Fi APIs directly; all privileged operations are sent to
 * the SystemUI worker through {@link ProxyClient}.
 */
public final class MainActivity extends Activity {
    public static final String EXTRA_FOCUS_SSID = "focus_ssid";

    private static final int COLOR_BG = 0xFFF5F7FA;
    private static final int COLOR_CARD = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFF111827;
    private static final int COLOR_MUTED = 0xFF6B7280;
    private static final int COLOR_ACCENT = 0xFF0F766E;
    private static final int COLOR_GREEN = 0xFF047857;
    private static final int COLOR_RED = 0xFFB91C1C;
    private static final int COLOR_STROKE = 0xFFE5E7EB;
    private static final int COLOR_FIELD_BG = 0xFFF9FAFB;
    private static final int COLOR_FIELD_STROKE = 0xFFD1D5DB;

    private ScrollView scrollView;
    private TextView ssidView;
    private TextView proxyView;
    private TextView moduleStatusView;
    private TextView formTitleView;
    private TextView formHintView;
    private TextView savedHeaderView;
    private TextView savedEmptyView;
    private EditText hostInput;
    private EditText portInput;
    private EditText exclusionsInput;
    private EditText pacInput;
    private Button toggleButton;
    private Button saveButton;
    private Button resetButton;
    private Button refreshButton;
    private Button addTileButton;
    private LinearLayout formCard;
    private LinearLayout savedContainer;

    private ProxyState lastState;
    private boolean connected;
    private String connectedSsid;
    private int connectedNetworkId = -1;
    private String formSsid;
    private boolean busy;
    private boolean focusOnOpen;
    private String focusSsid;
    private boolean windowFocused;
    private boolean everFocused;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleFocusIntent(getIntent());
        buildUi();
        renderSaved();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleFocusIntent(intent);
        if (!busy) {
            refreshState(true);
        }
    }

    private void handleFocusIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String ssid = intent.getStringExtra(EXTRA_FOCUS_SSID);
        if (ssid != null) {
            focusOnOpen = true;
            focusSsid = ssid;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) {
            refreshState(true);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            windowFocused = false;
            return;
        }
        if (windowFocused) {
            return;
        }
        windowFocused = true;
        if (everFocused && !busy) {
            // The notification shade may have toggled the proxy without pausing
            // this activity, so refresh the displayed state when focus returns.
            refreshState(false);
        }
        everFocused = true;
    }

    private void buildUi() {
        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(COLOR_BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(36));
        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.setFocusableInTouchMode(true);

        TextView title = text(getString(R.string.app_name), 28, COLOR_TEXT, true);
        root.addView(title);
        TextView subtitle = text("按 Wi-Fi 记住代理，在通知栏一键开关", 14, COLOR_MUTED, false);
        root.addView(subtitle, topParams(6));

        LinearLayout statusCard = card();
        root.addView(statusCard, topParams(20));

        TextView currentLabel = text("当前 Wi-Fi", 12, COLOR_ACCENT, true);
        statusCard.addView(currentLabel);
        ssidView = text("正在读取…", 22, COLOR_TEXT, true);
        statusCard.addView(ssidView, topParams(4));
        proxyView = text("—", 15, COLOR_TEXT, false);
        statusCard.addView(proxyView, topParams(8));
        moduleStatusView = text("", 12, COLOR_MUTED, false);
        moduleStatusView.setLineSpacing(dp(2), 1f);
        statusCard.addView(moduleStatusView, topParams(12));

        toggleButton = button("正在检测…", true);
        toggleButton.setOnClickListener(v -> toggleCurrent());
        statusCard.addView(toggleButton, topParams(16));

        refreshButton = button("刷新", false);
        addTileButton = button("添加到通知栏", false);
        refreshButton.setOnClickListener(v -> {
            if (!busy) {
                refreshState(true);
            }
        });
        addTileButton.setOnClickListener(v -> requestAddTile());
        statusCard.addView(buttonRow(refreshButton, addTileButton), topParams(16));

        formCard = card();
        root.addView(formCard, topParams(16));
        formTitleView = text("代理配置", 18, COLOR_TEXT, true);
        formCard.addView(formTitleView);
        formHintView = text("", 12, COLOR_MUTED, false);
        formHintView.setLineSpacing(dp(2), 1f);
        formCard.addView(formHintView, topParams(6));

        hostInput = input("例如 192.168.1.100", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI, false);
        portInput = input("7890", InputType.TYPE_CLASS_NUMBER, false);
        portInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        LinearLayout hostPortRow = new LinearLayout(this);
        hostPortRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout hostBox = new LinearLayout(this);
        hostBox.setOrientation(LinearLayout.VERTICAL);
        hostBox.addView(label("代理服务器"));
        hostBox.addView(hostInput, topParams(6));
        LinearLayout portBox = new LinearLayout(this);
        portBox.setOrientation(LinearLayout.VERTICAL);
        portBox.addView(label("端口"));
        portBox.addView(portInput, topParams(6));
        LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f);
        hostLp.rightMargin = dp(6);
        hostPortRow.addView(hostBox, hostLp);
        LinearLayout.LayoutParams portLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        portLp.leftMargin = dp(6);
        hostPortRow.addView(portBox, portLp);
        formCard.addView(hostPortRow, topParams(16));

        exclusionsInput = input("例如 localhost,10.0.0.0/8（可选）",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, true);
        formCard.addView(label("不走代理的地址", 14), topParams(14));
        formCard.addView(exclusionsInput, topParams(6));

        pacInput = input("例如 https://example.com/proxy.pac（可选）",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false);
        formCard.addView(label("PAC 地址", 14), topParams(14));
        formCard.addView(pacInput, topParams(6));

        saveButton = button("保存并启用", true);
        resetButton = button("重新读取", false);
        saveButton.setOnClickListener(v -> saveForm());
        resetButton.setOnClickListener(v -> resetForm());
        formCard.addView(buttonRow(saveButton, resetButton), topParams(18));

        savedHeaderView = text("已保存的 Wi-Fi", 18, COLOR_TEXT, true);
        root.addView(savedHeaderView, topParams(26));
        savedContainer = new LinearLayout(this);
        savedContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(savedContainer, topParams(6));

        TextView footer = text(
                "代理会写入系统当前 Wi-Fi 的 HTTP 代理设置。切换只影响当前连接的 Wi-Fi；"
                        + "关闭时自动保存该网络此前的代理配置，再次开启时恢复。",
                12, COLOR_MUTED, false);
        footer.setLineSpacing(dp(2), 1f);
        root.addView(footer, topParams(24));

        setContentView(scrollView);
        root.requestFocus();
        scrollView.post(() -> scrollView.scrollTo(0, 0));
        fillForm();
    }

    private void refreshState(final boolean populateForm) {
        if (busy) {
            return;
        }
        setModuleStatus("正在检测系统界面模块…", COLOR_MUTED);
        if (lastState == null) {
            toggleButton.setEnabled(false);
            toggleButton.setText("正在检测…");
        }
        ProxyClient.query(this, new ProxyClient.StateCallback() {
            @Override
            public void onResult(ProxyState state) {
                if (busy) {
                    return;
                }
                applyState(state, populateForm);
            }

            @Override
            public void onError(String code, String message) {
                if (busy) {
                    return;
                }
                String friendly = ProxyProtocol.friendlyError(code, message);
                setModuleStatus(friendly, COLOR_RED);
                if (ProxyProtocol.ERROR_MODULE_UNAVAILABLE.equals(code)
                        || ProxyProtocol.ERROR_PERMISSION_DENIED.equals(code)) {
                    lastState = null;
                    connected = false;
                    connectedSsid = null;
                    connectedNetworkId = -1;
                    ssidView.setText("状态未知");
                    proxyView.setText("—");
                    updateToggleButton();
                    updateSaveControls();
                } else {
                    toast(friendly);
                    updateToggleButton();
                }
                renderSaved();
            }
        });
    }

    private void applyState(ProxyState state, boolean populateForm) {
        lastState = state;
        connected = state.connected;
        connectedSsid = state.connected ? state.ssid : null;
        connectedNetworkId = state.connected ? state.networkId : -1;
        setModuleStatus("系统界面模块已连接", COLOR_GREEN);
        if (state.connected) {
            ssidView.setText(state.ssid);
            if (state.active()) {
                proxyView.setText("代理已开启 · " + state.proxy.modeLabel()
                        + " · " + state.proxy.summary());
            } else {
                proxyView.setText("代理已关闭");
            }
        } else {
            ssidView.setText("未连接 Wi-Fi");
            proxyView.setText("—");
        }
        if (populateForm) {
            formSsid = connectedSsid;
            fillForm();
        }
        updateToggleButton();
        updateSaveControls();
        renderSaved();
        if (populateForm && focusOnOpen) {
            focusOnOpen = false;
            if (connected && (focusSsid == null || focusSsid.equals(connectedSsid))) {
                scrollView.post(() -> scrollView.smoothScrollTo(0, formCard.getTop()));
            }
        }
    }

    private void updateToggleButton() {
        if (busy) {
            return;
        }
        if (lastState == null) {
            toggleButton.setEnabled(true);
            toggleButton.setText("重新检测模块");
            return;
        }
        if (!lastState.connected) {
            toggleButton.setEnabled(true);
            toggleButton.setText("等待 Wi-Fi 连接");
            return;
        }
        toggleButton.setEnabled(true);
        if (lastState.active()) {
            toggleButton.setText("关闭当前 Wi-Fi 代理");
        } else if (ProxyStore.get(this, lastState.ssid) != null) {
            toggleButton.setText("开启当前 Wi-Fi 代理");
        } else {
            toggleButton.setText("为当前 Wi-Fi 配置代理");
        }
    }

    private void toggleCurrent() {
        if (busy) {
            return;
        }
        if (lastState == null || !lastState.connected) {
            refreshState(true);
            return;
        }
        if (!lastState.active() && ProxyStore.get(this, lastState.ssid) == null) {
            formSsid = lastState.ssid;
            fillForm();
            toast("请先填写并保存该 Wi-Fi 的代理配置");
            hostInput.requestFocus();
            return;
        }
        setBusy(true);
        ProxyToggle.toggle(this, new ProxyToggle.Callback() {
            @Override
            public void onStateChanged(ProxyState state, String message) {
                busy = false;
                setBusy(false);
                applyState(state, false);
                toast(message);
            }

            @Override
            public void onNeedsConfig(ProxyState state) {
                busy = false;
                setBusy(false);
                applyState(state, false);
                formSsid = state.ssid;
                fillForm();
                toast("还没有为「" + state.ssid + "」保存代理配置");
            }

            @Override
            public void onNeedsWifi(ProxyState state) {
                busy = false;
                setBusy(false);
                applyState(state, false);
                toast("请先连接 Wi-Fi");
            }

            @Override
            public void onError(String code, String message, ProxyState state) {
                busy = false;
                setBusy(false);
                String friendly = ProxyProtocol.friendlyError(code, message);
                toast(friendly);
                if (ProxyProtocol.ERROR_MODULE_UNAVAILABLE.equals(code)
                        || ProxyProtocol.ERROR_PERMISSION_DENIED.equals(code)) {
                    lastState = null;
                    connected = false;
                    connectedSsid = null;
                    connectedNetworkId = -1;
                    ssidView.setText("状态未知");
                    proxyView.setText("—");
                    setModuleStatus(friendly, COLOR_RED);
                    updateToggleButton();
                    updateSaveControls();
                    renderSaved();
                } else if (state != null) {
                    applyState(state, false);
                } else {
                    refreshState(false);
                }
            }
        });
    }

    private void saveForm() {
        if (busy) {
            return;
        }
        if (formSsid == null || formSsid.isEmpty()) {
            toast("请先连接 Wi-Fi");
            return;
        }
        ProxyConfig config = readForm();
        if (config == null) {
            return;
        }
        if (!ProxyStore.put(this, formSsid, config)) {
            toast("保存配置失败");
            return;
        }
        renderSaved();
        boolean current = connected && formSsid.equals(connectedSsid);
        if (!current) {
            toast("已保存到「" + formSsid + "」");
            fillForm();
            return;
        }
        if (lastState == null) {
            toast("已保存；当前无法读取系统状态，请稍后重试应用");
            updateSaveControls();
            return;
        }
        if (lastState.active() && lastState.proxy.sameAs(config)) {
            toast("已保存；当前 Wi-Fi 正在使用该配置");
            fillForm();
            return;
        }
        setBusy(true);
        ProxyClient.set(this, lastState, config, new ProxyClient.CommandCallback() {
            @Override
            public void onResult(ProxyState state, ProxyConfig captured) {
                busy = false;
                setBusy(false);
                applyState(state, false);
                toast("已保存并启用代理 · " + state.ssid);
            }

            @Override
            public void onError(String code, String message) {
                busy = false;
                setBusy(false);
                String friendly = ProxyProtocol.friendlyError(code, message);
                toast(friendly);
                if (ProxyProtocol.ERROR_MODULE_UNAVAILABLE.equals(code)
                        || ProxyProtocol.ERROR_PERMISSION_DENIED.equals(code)) {
                    lastState = null;
                    connected = false;
                    connectedSsid = null;
                    connectedNetworkId = -1;
                    ssidView.setText("状态未知");
                    proxyView.setText("—");
                    setModuleStatus(friendly, COLOR_RED);
                    updateToggleButton();
                    updateSaveControls();
                    renderSaved();
                } else {
                    refreshState(false);
                }
            }
        });
    }

    private ProxyConfig readForm() {
        String pac = pacInput.getText().toString().trim();
        if (!pac.isEmpty()) {
            if (!pac.startsWith("http://") && !pac.startsWith("https://")) {
                toast("PAC 地址必须以 http:// 或 https:// 开头");
                pacInput.requestFocus();
                return null;
            }
            return ProxyConfig.pacProxy(pac);
        }
        String host = hostInput.getText().toString().trim();
        if (host.isEmpty()) {
            toast("请填写代理服务器地址");
            hostInput.requestFocus();
            return null;
        }
        String portText = portInput.getText().toString().trim();
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            toast("端口必须是 1 到 65535 的数字");
            portInput.requestFocus();
            return null;
        }
        if (port < 1 || port > 65535) {
            toast("端口必须是 1 到 65535 的数字");
            portInput.requestFocus();
            return null;
        }
        List<String> exclusions = ProxyConfig.parseExclusions(
                exclusionsInput.getText().toString());
        return ProxyConfig.staticProxy(host, port, exclusions);
    }

    private void resetForm() {
        if (busy) {
            return;
        }
        if (connected && (formSsid == null || !formSsid.equals(connectedSsid))) {
            formSsid = connectedSsid;
            fillForm();
            return;
        }
        fillForm();
    }

    private void fillForm() {
        boolean hasTarget = formSsid != null && !formSsid.isEmpty();
        ProxyConfig config = null;
        if (hasTarget) {
            boolean current = connected && formSsid.equals(connectedSsid);
            if (current) {
                if (lastState != null && lastState.active()) {
                    config = lastState.proxy;
                } else {
                    config = ProxyStore.get(this, formSsid);
                }
            } else {
                config = ProxyStore.get(this, formSsid);
            }
        }
        if (config == null) {
            hostInput.setText("");
            portInput.setText("");
            exclusionsInput.setText("");
            pacInput.setText("");
        } else if (config.type == ProxyConfig.TYPE_PAC) {
            hostInput.setText("");
            portInput.setText("");
            exclusionsInput.setText("");
            pacInput.setText(config.pacUrl);
        } else {
            hostInput.setText(config.host);
            portInput.setText(String.valueOf(config.port));
            exclusionsInput.setText(ProxyConfig.joinExclusions(config.exclusions));
            pacInput.setText("");
        }

        boolean current = hasTarget && connected && formSsid.equals(connectedSsid);
        if (!hasTarget) {
            formTitleView.setText("连接 Wi-Fi 后配置");
            formHintView.setText("连接 Wi-Fi 后，这里会显示当前网络的代理。关闭代理时"
                    + "自动记住当前系统代理，再次打开时自动恢复。");
        } else if (current) {
            formTitleView.setText("当前 Wi-Fi · " + formSsid);
            formHintView.setText("关闭代理时自动记住当前系统代理；再次打开时恢复。"
                    + "保存后会立即应用到当前 Wi-Fi。PAC 地址非空时优先使用 PAC。");
        } else {
            formTitleView.setText("已保存的 Wi-Fi · " + formSsid);
            formHintView.setText("配置已保存到该 Wi-Fi。连接后由通知栏开关自动恢复；"
                    + "PAC 地址非空时优先使用 PAC。");
        }
        boolean enabled = hasTarget && !busy;
        hostInput.setEnabled(enabled);
        portInput.setEnabled(enabled);
        exclusionsInput.setEnabled(enabled);
        pacInput.setEnabled(enabled);
        updateSaveControls();
    }

    private void updateSaveControls() {
        if (busy) {
            saveButton.setEnabled(false);
            resetButton.setEnabled(false);
            saveButton.setText("处理中…");
            return;
        }
        boolean hasTarget = formSsid != null && !formSsid.isEmpty();
        boolean current = hasTarget && connected && formSsid.equals(connectedSsid);
        saveButton.setEnabled(hasTarget);
        saveButton.setText(current ? "保存并启用" : "保存配置");
        resetButton.setEnabled(hasTarget);
        resetButton.setText(
                connected && hasTarget && !formSsid.equals(connectedSsid)
                        ? "编辑当前 Wi-Fi" : "重新读取");
    }

    private void setBusy(boolean value) {
        busy = value;
        toggleButton.setEnabled(!value && lastState != null);
        if (value) {
            toggleButton.setText("处理中…");
            saveButton.setEnabled(false);
            resetButton.setEnabled(false);
            saveButton.setText("处理中…");
        } else {
            updateToggleButton();
            updateSaveControls();
            boolean enabled = formSsid != null && !busy;
            hostInput.setEnabled(enabled);
            portInput.setEnabled(enabled);
            exclusionsInput.setEnabled(enabled);
            pacInput.setEnabled(enabled);
        }
    }

    private void renderSaved() {
        List<ProxyStore.Entry> entries = ProxyStore.getAll(this);
        savedHeaderView.setText("已保存的 Wi-Fi（" + entries.size() + "）");
        savedContainer.removeAllViews();
        if (entries.isEmpty()) {
            String message;
            if (connected && lastState != null && lastState.active()) {
                message = "当前 Wi-Fi 的代理正在运行。关闭一次通知栏开关，它的配置会自动保存到这里。";
            } else {
                message = "还没有保存的代理配置。为当前 Wi-Fi 填写并保存后，会出现在这里。";
            }
            savedEmptyView = text(message, 13, COLOR_MUTED, false);
            savedEmptyView.setLineSpacing(dp(2), 1f);
            savedContainer.addView(savedEmptyView, topParams(8));
            return;
        }
        for (ProxyStore.Entry entry : entries) {
            final String ssid = entry.ssid;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(14), dp(12), dp(14), dp(10));
            item.setBackground(rounded(COLOR_CARD, 12, 1, COLOR_STROKE));
            boolean isCurrent = connected && ssid.equals(connectedSsid);
            TextView title = text(ssid + (isCurrent ? "  ·  当前" : ""), 15,
                    COLOR_TEXT, true);
            item.addView(title);
            TextView summary = text(entry.config.modeLabel() + " · "
                    + entry.config.summary(), 13, COLOR_MUTED, false);
            summary.setLineSpacing(dp(1), 1f);
            item.addView(summary, topParams(4));
            if (!entry.config.exclusions.isEmpty()) {
                TextView bypass = text("不走代理：" + String.join(", ", entry.config.exclusions),
                        12, COLOR_MUTED, false);
                bypass.setLineSpacing(dp(1), 1f);
                item.addView(bypass, topParams(3));
            }
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            TextView edit = actionText("编辑", COLOR_ACCENT);
            edit.setOnClickListener(v -> startEdit(ssid));
            TextView delete = actionText("删除", COLOR_RED);
            delete.setOnClickListener(v -> confirmDelete(ssid));
            actions.addView(edit);
            actions.addView(delete, leftParams(20));
            item.addView(actions, topParams(6));
            savedContainer.addView(item, topParams(10));
        }
    }

    private void startEdit(String ssid) {
        if (busy) {
            return;
        }
        formSsid = ssid;
        fillForm();
        if (formCard.getParent() != null) {
            scrollView.post(() -> scrollView.smoothScrollTo(0, formCard.getTop()));
        }
    }

    private void confirmDelete(String ssid) {
        if (busy) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除「" + ssid + "」的配置？")
                .setMessage("只会删除记住的代理配置，不会关闭当前已生效的代理。")
                .setPositiveButton("删除", (dialog, which) -> {
                    ProxyStore.remove(this, ssid);
                    if (ssid.equals(formSsid)) {
                        formSsid = connected ? connectedSsid : null;
                        fillForm();
                    }
                    updateToggleButton();
                    renderSaved();
                    toast("已删除");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestAddTile() {
        if (Build.VERSION.SDK_INT < 33) {
            toast("请打开系统的快捷设置编辑页面，将「Wi-Fi 代理」添加到通知栏");
            return;
        }
        ComponentName component = new ComponentName(this, ProxyTileService.class);
        StatusBarManager statusBarManager = getSystemService(StatusBarManager.class);
        if (statusBarManager == null) {
            toast("当前系统不支持自动添加，请在快捷设置编辑页手动添加");
            return;
        }
        try {
            statusBarManager.requestAddTileService(component, getString(R.string.tile_label),
                    Icon.createWithResource(this, R.drawable.ic_tile_globe), getMainExecutor(),
                    result -> {
                        String message;
                        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                            message = "已添加到通知栏快捷设置";
                        } else if (result
                                == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                            message = "通知栏开关已经存在";
                        } else if (result
                                == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                            message = "未添加通知栏开关";
                        } else {
                            message = "添加开关失败（" + result + "）";
                        }
                        toast(message);
                    });
        } catch (Throwable t) {
            toast("添加失败，请在快捷设置编辑页手动添加：" + t.getClass().getSimpleName());
        }
    }

    private void setModuleStatus(String text, int color) {
        moduleStatusView.setText(text);
        moduleStatusView.setTextColor(color);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(rounded(COLOR_CARD, 18, 1, COLOR_STROKE));
        card.setElevation(dp(1));
        return card;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private TextView label(String value) {
        return label(value, 13);
    }

    private TextView label(String value, int size) {
        return text(value, size, 0xFF374151, false);
    }

    private EditText input(String hint, int inputType, boolean multiline) {
        EditText input = new EditText(this);
        input.setTextSize(16);
        input.setTextColor(COLOR_TEXT);
        input.setHintTextColor(0xFF9CA3AF);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setBackground(rounded(COLOR_FIELD_BG, 10, 1, COLOR_FIELD_STROKE));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (multiline) {
            input.setGravity(Gravity.TOP | Gravity.START);
            input.setMinLines(2);
            input.setMaxLines(4);
        } else {
            input.setSingleLine(true);
        }
        return input;
    }

    private Button button(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? Color.WHITE : COLOR_ACCENT);
        Drawable content = primary
                ? rounded(COLOR_ACCENT, 12, 0, 0)
                : rounded(COLOR_CARD, 12, 1, COLOR_ACCENT);
        ColorStateList rippleColor = ColorStateList.valueOf(
                primary ? 0x40FFFFFF : 0x330F766E);
        button.setBackground(new RippleDrawable(rippleColor, content, null));
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(12), dp(11), dp(12), dp(11));
        button.setStateListAnimator(null);
        button.setElevation(0);
        return button;
    }

    private LinearLayout buttonRow(Button left, Button right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(6);
        row.addView(left, leftLp);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.leftMargin = dp(6);
        row.addView(right, rightLp);
        return row;
    }

    private TextView actionText(String value, int color) {
        TextView view = text(value, 14, color, true);
        view.setPadding(0, dp(6), 0, dp(2));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private GradientDrawable rounded(int color, float radiusDp, float strokeDp,
            int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            drawable.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        }
        return drawable;
    }

    private LinearLayout.LayoutParams topParams(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topDp);
        return params;
    }

    private LinearLayout.LayoutParams leftParams(int leftDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(leftDp);
        return params;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(getApplicationContext(), message, Toast.LENGTH_LONG).show();
    }
}
