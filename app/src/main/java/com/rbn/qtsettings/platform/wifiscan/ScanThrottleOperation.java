package com.rbn.qtsettings.platform.wifiscan;

import android.os.IBinder;
import android.os.SystemClock;
import com.rbn.qtsettings.platform.privileged.PrivilegedServer;
import java.lang.reflect.InvocationTargetException;

/**
 * Runs only inside {@link PrivilegedServer} (root app_process or a Shizuku UserService).
 * Resolve the device's own AIDL stub: transaction numbers vary between Android versions.
 * No Settings.Global fallback: modern Wi-Fi uses its own configuration store.
 */
public final class ScanThrottleOperation {
    public static final String ID = "wifi_scan_throttle";
    public static final int READ = -1;
    public static final int OFF = 0;
    public static final int ON = 1;

    private ScanThrottleOperation() {}

    /** {@link #READ} reads; {@link #OFF}/{@link #ON} write and verify the live system value. */
    public static int execute(int request) {
        if (request < READ || request > ON) return PrivilegedServer.FAILED;
        try {
            Class<?> manager = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "wifi");
            if (binder == null) return PrivilegedServer.FAILED;
            Class<?> api = Class.forName("android.net.wifi.IWifiManager");
            Object service = Class.forName("android.net.wifi.IWifiManager$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            // Resolve both methods even on a read, so setup rejects unsupported systems early.
            java.lang.reflect.Method read = api.getMethod("isScanThrottleEnabled");
            java.lang.reflect.Method write = api.getMethod("setScanThrottleEnabled", boolean.class);
            if (request == READ) return (boolean) read.invoke(service) ? ON : OFF;
            write.invoke(service, request == ON);
            long deadline = SystemClock.elapsedRealtime() + 2_000;
            do {
                int actual = (boolean) read.invoke(service) ? ON : OFF;
                if (actual == request) return actual;
                SystemClock.sleep(50);
            } while (SystemClock.elapsedRealtime() < deadline);
            return PrivilegedServer.NOT_APPLIED;
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return PrivilegedServer.UNSUPPORTED;
        } catch (InvocationTargetException e) {
            return e.getCause() instanceof SecurityException ? PrivilegedServer.DENIED : PrivilegedServer.FAILED;
        } catch (SecurityException e) {
            return PrivilegedServer.DENIED;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return PrivilegedServer.FAILED;
        }
    }
}
