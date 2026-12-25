package io.github.xiazunyang.wifiproxytile;

import android.content.Context;
import android.content.IntentFilter;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Vector / LSPosed entry point.
 *
 * <p>Only SystemUI is targeted. The hook waits for SystemUI's Application object and
 * registers the app-facing command receiver there, because SystemUI already holds
 * {@code NETWORK_SETTINGS}, {@code CHANGE_WIFI_STATE}, and the other permissions
 * needed to change a saved Wi-Fi proxy.</p>
 */
public final class WifiProxyModule extends XposedModule {
    private static final String TAG = "WifiProxyTile";
    private static final String SYSTEM_UI_PACKAGE = "com.android.systemui";
    private static final String SYSTEM_UI_APPLICATION =
            "com.android.systemui.SystemUIApplication";

    private final List<XposedInterface.HookHandle> hookHandles = new ArrayList<>();
    private boolean installed;
    private SystemUiProxyReceiver receiver;

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (installed || !SYSTEM_UI_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        installed = true;
        try {
            Method onCreate = findNoArgMethod(
                    Class.forName(SYSTEM_UI_APPLICATION, false, param.getClassLoader()),
                    "onCreate");
            if (onCreate == null) {
                throw new NoSuchMethodException(SYSTEM_UI_APPLICATION + ".onCreate()");
            }
            hookHandles.add(hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            installReceiver((Context) chain.getThisObject());
                        } catch (Throwable t) {
                            Log.e(TAG, "failed to install SystemUI receiver", t);
                            log(Log.ERROR, TAG, "failed to install SystemUI receiver: " + t);
                        }
                        return result;
                    }));
            Log.i(TAG, "waiting for SystemUIApplication.onCreate");
            log(Log.INFO, TAG, "hook installed in " + SYSTEM_UI_PACKAGE);
        } catch (Throwable t) {
            Log.e(TAG, "failed to hook SystemUIApplication", t);
            log(Log.ERROR, TAG, "failed to hook SystemUIApplication: " + t);
        }
    }

    private void installReceiver(Context context) {
        if (receiver != null) {
            return;
        }
        receiver = new SystemUiProxyReceiver(context);
        IntentFilter filter = new IntentFilter();
        filter.addAction(ProxyProtocol.ACTION_QUERY);
        filter.addAction(ProxyProtocol.ACTION_SET);
        filter.addAction(ProxyProtocol.ACTION_CLEAR);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter,
                    ProxyProtocol.PERMISSION, null, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter,
                    ProxyProtocol.PERMISSION, null);
        }
        Log.i(TAG, "SystemUI proxy receiver ready");
        log(Log.INFO, TAG, "SystemUI proxy receiver ready");
    }

    private static Method findNoArgMethod(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null) {
            try {
                Method method = current.getDeclaredMethod(name);
                if (method.getParameterCount() == 0) {
                    return method;
                }
            } catch (NoSuchMethodException ignored) {
                // Try the superclass.
            }
            current = current.getSuperclass();
        }
        return null;
    }

}
