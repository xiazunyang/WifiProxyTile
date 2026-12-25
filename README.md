# WiFi代理开关（Vector / LSPosed）

一个 Vector（API 102，兼容 LSPosed）模块：在通知栏快捷设置中添加 **WiFi代理**
开关，控制当前连接 Wi-Fi 的系统 HTTP 代理。关闭代理时按 SSID 记住当前代理配置，
再次打开时自动恢复。

- 包名：`io.github.xiazunyang.wifiproxytile`
- 版本：1.6（versionCode 7）
- APK：[build/WifiProxyTile.apk](build/WifiProxyTile.apk)
  （SHA-256：`e81e44a1000655caecf3346e12b357cf6b58389fec3d7e8db5342ec48a6d425b`）
- 源码仓库：https://github.com/xiazunyang/WifiProxyTile
- Xposed Modules Repo：https://github.com/Xposed-Modules-Repo/io.github.xiazunyang.wifiproxytile
- 已验证设备：nubia NX769J（Android 14 / API 34）
- 已验证框架：Vector 2.2（3080，API 102）

![主界面](docs/main-active.png)

## 功能

- 通知栏快捷设置开关“WiFi代理”，实时显示当前 Wi-Fi 的代理状态；开启为蓝色
  背景，关闭为灰色背景，与勿扰/NFC 等系统磁贴一致。
- 磁贴图标使用附件提供的地球 SVG。附件 SVG 本身没有透明度；开启和关闭时
  图标均为不透明纯白，与快捷设置中其它关闭态图标一致，状态由系统磁贴的
  蓝/灰背景表示。
- 桌面启动图标使用同一地球 SVG（青绿色圆角底 + 白色地球），程序内标题和
  系统显示的应用名称统一为“WiFi代理开关”。
- 关闭开关时，记录当前 Wi-Fi 在系统中原本使用的代理（静态主机/端口、PAC 地址、
  不走代理的地址），然后把系统 Wi-Fi 代理设为“无”。
- 再次打开开关时，恢复该 SSID 之前保存的代理配置；无需重新手动填写。
- 每个 SSID 独立保存，切换 Wi-Fi 后不会把 A 网络的代理写到 B 网络。
- 主界面可以查看当前状态、直接编辑并应用当前 Wi-Fi 的代理、管理已保存网络。
- 支持静态 HTTP 代理和 PAC 地址；PAC 地址非空时优先使用 PAC。
- 通过“添加到通知栏”按钮请求系统把开关加入快捷设置；也可以手动在快捷设置
编辑页添加。

桌面启动图标（外框尺寸不变，地球图案已缩小并居中）：

![启动图标](docs/app-icon.png)

## 状态显示

快捷设置磁贴使用系统标准的 active/inactive 背景。地球图标在两种状态下均为
不透明纯白，不额外降低透明度；状态由蓝/灰背景区分：

| 状态 | 磁贴背景 | 地球图标 |
| --- | --- | --- |
| 开启 | 蓝色（与勿扰/NFC 开启时一致） | 白色（100% 白） |
| 关闭 | 灰色（与勿扰/NFC 关闭时一致） | 纯白（不透明，与其它关闭态图标一致） |

图标源文件：[docs/earth-original.svg](docs/earth-original.svg)。

开启：

![快捷设置开启](docs/qs-on-tile.png)

关闭：

![快捷设置关闭](docs/qs-off-tile.png)

完整快捷设置截图：[开启](docs/qs-on.png)、[关闭](docs/qs-off.png)。

## 安装与启用

1. 安装 APK：

   可以从 [GitHub Releases](https://github.com/xiazunyang/WifiProxyTile/releases)
   或 [Xposed Modules Repo](https://github.com/Xposed-Modules-Repo/io.github.xiazunyang.wifiproxytile/releases)
   下载发布 APK，也可以本地构建后安装：

   ```sh
   adb install -r WifiProxyTile.apk
   ```

2. 在 Vector 管理器中启用模块 **WiFi代理开关**，作用域只勾选
   **系统界面（`com.android.systemui`）**。

   也可以用 Vector CLI：

   ```sh
   adb shell 'su -c "/data/adb/lspd/cli modules enable io.github.xiazunyang.wifiproxytile"'
   adb shell 'su -c "/data/adb/lspd/cli scope set io.github.xiazunyang.wifiproxytile com.android.systemui/0"'
   ```

3. 重启系统界面或重启设备，使 SystemUI 加载模块。

   ```sh
   adb shell 'su -c "killall com.android.systemui"'
   ```

4. 打开“WiFi代理开关”：
   - 点击 **添加到通知栏**，在系统弹窗中确认；或
   - 下拉通知栏，编辑快捷设置，把“WiFi代理”拖到快捷设置中。

5. 在“代理配置”中填写当前 Wi-Fi 的代理并点击 **保存并启用**；如果该 Wi-Fi
   原本已经在系统 WLAN 设置里配置了代理，也可以直接使用通知栏开关：第一次
   关闭时会自动记住原有配置。

## 使用方式

- 当前 Wi-Fi 代理已开启：点击开关，保存当前代理配置并关闭代理（系统当前
  Wi-Fi 立即变为直连）。
- 当前 Wi-Fi 代理已关闭且保存过配置：点击开关，自动恢复该 Wi-Fi 的代理。
- 当前 Wi-Fi 代理已关闭且没有保存配置：点击开关会打开本应用，并定位到当前
  Wi-Fi 的配置表单。
- 通知栏快捷设置中的开关与主界面的切换按钮使用同一套逻辑。

主界面修改端口即时生效的效果（测试时从 7897 改为 7898 再改回 7897）：
`dumpsys wifi` 中的 `HttpProxy` 会立即从
`[192.168.4.51] 7897` 变为 `[192.168.4.51] 7898`，无需重连 Wi-Fi。

## 实现结构

```text
ProxyTileService / MainActivity
        │
        │  ordered broadcast（JSON；发送方必须持有本应用签名权限）
        ▼
SystemUI 进程里的 SystemUiProxyReceiver
        │
        ├─ WifiManager.getConfiguredNetworks() / getConnectionInfo()
        ├─ WifiManager.save(config, listener)  （@SystemApi，反射调用）
        └─ ProxyInfo / WifiConfiguration.setHttpProxy(...)
```

关键点：

- 本应用自身**不申请** Wi-Fi 配置权限，也不直接修改系统设置。真正的修改发生
  在 SystemUI 进程中，利用 SystemUI 已有的 `NETWORK_SETTINGS`、
  `CHANGE_WIFI_STATE` 和 `READ_WIFI_CREDENTIAL` 权限完成。
- `SystemUiProxyReceiver` 用 `registerReceiver(..., "io.github.xiazunyang.wifiproxytile.permission.CONTROL", ...)`
  注册，该权限是 `signature` 级别，只有同签名的本应用能发送命令。
  Android 14 上还会额外校验 `getSentFromPackage()`。
- 写回代理使用框架的 `WifiManager.save(config, listener)`，而不是
  `updateNetwork()`。后者只持久化配置；`save()` 会进入
  `ClientModeImpl` 的 `CMD_SAVE_NETWORK` 分支，在代理变化时调用
  `IpClient.setHttpProxy(...)`，因此当前连接无需重连即可生效。该方法是
  `@SystemApi`，模块在 SystemUI 进程内通过反射调用。
- `save()` 本身是异步提交到 Wi-Fi 线程的。SystemUI worker 用
  `goAsync()` 保持广播结果，并轮询到新代理配置真正可见后才返回，避免
  磁贴/主界面拿到旧状态（开启后仍显示关闭，或关闭后仍显示开启）。
- 如果某些 ROM 的隐藏 API 策略阻止 `save()`，会退回
  `updateNetwork()` 持久化配置；此时配置会在下次连接该 Wi-Fi 时生效，
  当前连接可能需要手动重连。已验证设备上走的是 `save()` 即时生效路径。
- 每个 SSID 的代理配置保存在本应用私有的
  `SharedPreferences`（`wifi_proxy_configs.xml`）中。
- 关闭代理前会先把当前代理写入本地存储，再发清除命令；即使应用进程在
  收到清除结果前被杀，配置也不会丢失。
- 主界面在从通知栏返回时会根据窗口焦点刷新状态，因此从快捷设置切换后
  回到应用仍能看到最新状态。

## 验证结果

测试设备当时连接 Wi-Fi `sn-cn`，系统原始代理为
`192.168.4.51:7897`。

1. 模块启用后，SystemUI 日志：

   ```text
   I WifiProxyTile: hook installed in com.android.systemui
   I WifiProxyTile: SystemUI proxy receiver ready
   ```

2. 用通知栏开关关闭：

   ```text
   I WifiProxyTile: proxy config saved through WifiManager.save for network 18
   I WifiProxyTile: disabled proxy for sn-cn, captured 192.168.4.51:7897
   D WifiClientModeImpl: Reconfiguring proxy on connection
   ```

   此时 `dumpsys wifi` 的当前连接 `HttpProxy` 为空，
   `WifiConfigStore.xml` 中该网络为 `ProxySettings=NONE`。快捷设置开关变成
   灰色背景、白色不透明地球图标，副标题为“已关闭 · sn-cn · 点击开启”，
   应用私有配置中已保存 `192.168.4.51:7897`。

3. 再点一次开关：

   ```text
   I WifiProxyTile: enabled proxy for sn-cn: 192.168.4.51:7897
   D WifiClientModeImpl: Reconfiguring proxy on connection
   ```

   `dumpsys wifi` 的 `HttpProxy` 恢复为 `[192.168.4.51] 7897`。
   快捷设置开关恢复蓝色背景和白色地球图标，副标题为
   “已开启 · sn-cn · 192.168.4.51:7897”。

4. 关闭代理后重启 SystemUI，再点击开关仍能恢复；证明配置在 SystemUI/模块
   重新加载后仍然可用。

5. 在主界面编辑端口 7897 → 7898 → 7897，每次都立即更新了当前连接的
   `HttpProxy`，并同步更新了持久化配置。

6. 点击“添加到通知栏”弹出了系统确认对话框，确认后开关出现在快捷设置编辑
   列表中；从通知栏点击开关后回到应用，主界面会刷新为关闭状态。

7. 在快捷设置已展开的情况下直接点击磁贴，背景和图标在 1 秒内完成切换
   （开启：蓝底 + 白色地球；关闭：灰底 + 白色地球），无需关闭再打开
   快捷设置。主界面切换代理后重新打开快捷设置，磁贴也会同步到正确状态。

8. v1.3 修复了 `WifiManager.save()` 异步提交导致的响应状态竞态。通过应用 UID
   直接发送控制命令验证：SET/CLEAR 返回的 `state` 分别立即为开启/关闭，
   日志显示代理变更在 `visible after 45–108ms` 后返回，连续操作未再导致
   SystemUI 重启。

9. v1.5 启动图标已替换为同一地球 SVG（青绿色圆角底 + 白色地球）。外框尺寸
   保持不变，只把地球图案缩小并居中；系统应用信息页已显示新图标及
   `WiFi代理开关`，APK 清单标签和程序内标题同步。

10. v1.6 将应用 ID 改为 `io.github.xiazunyang.wifiproxytile`，以满足
    Xposed Modules Repo 对 Application ID 的要求（`io.github.{username}`）；
    功能、图标和配置格式不变。

## 构建

需要 JDK 17+、Android SDK Platform 36、build-tools 36.0.0。
项目内已放置编译所需的 libxposed API / Service 102.0.0 库。

```bash
./build.sh
```

输出：`build/WifiProxyTile.apk`

## 已知限制

- 只控制当前 Wi-Fi 的系统 HTTP 代理（`WifiConfiguration` 中的代理设置），
  不控制 VPN、全局 `http_proxy` 或移动网络代理。
- 依赖 Vector/LSPosed 将模块注入 SystemUI；未启用模块或未勾选系统界面作用域
  时，快捷设置会显示“模块未运行”。
- 仅在 Android 14（nubia NX769J）+ Vector 2.2 上完成端到端验证；其他
  Android 版本、厂商 ROM 若修改了 SystemUI/Wi-Fi 实现，需要重新验证。
- PAC 配置的保存/恢复逻辑已实现，但本次设备环境没有实际 PAC 服务器可测，
  未做端到端验证。

## 目录

```text
src/com/rea/wifiproxytile/
  WifiProxyModule.java        Vector/LSPosed 入口；Hook SystemUIApplication
  SystemUiProxyReceiver.java  SystemUI 内的权限工作进程
  ProxyTileService.java       快捷设置 TileService
  MainActivity.java           配置与状态界面
  ProxyClient.java            应用侧广播客户端
  ProxyToggle.java            关闭保存 / 打开恢复的共享逻辑
  ProxyStore.java             按 SSID 保存配置
  ProxyProtocol.java          跨进程协议常量与错误文案
  ProxyConfig.java            代理配置模型
  ProxyState.java             当前网络状态模型
res/                         图标、主题、文案
rootfiles/META-INF/xposed/   模块入口与默认作用域
docs/                        界面截图
```

## 许可证

项目代码使用 [MIT License](LICENSE)。编译依赖的 libxposed API / Service
使用 Apache License 2.0，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
