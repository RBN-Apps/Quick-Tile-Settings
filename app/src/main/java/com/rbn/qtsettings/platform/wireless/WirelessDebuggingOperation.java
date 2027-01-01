package com.rbn.qtsettings.platform.wireless;

import android.os.IBinder;
import com.rbn.qtsettings.platform.privileged.PrivilegedServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;

/** Fixed reads and writes for the debugging controls, under the selected Root or Shizuku identity. */
public final class WirelessDebuggingOperation {
    public static final String SETTINGS = "wireless_debugging_settings";
    public static final String PORT = "wireless_debugging_port";
    public static final int READ = -1;
    public static final int WIRELESS = 1;
    public static final int USB = 2;
    public static final int DEVELOPER = 4;
    public static final int STATE_BITS = WIRELESS | USB | DEVELOPER;
    private static final int STATE_WIDTH = 3;
    private static final int ENABLE = 1 << 3;
    private static final int DISABLE = 1 << 4;
    private static final int RESTORE = 1 << 9;
    private static final int ALLOW_WITHOUT_DEVELOPER = 1 << 10;

    public static final int NEEDS_WRITE = -1;
    public static final int NO_CYCLE_STATES = 1 << 6;
    public static final int DEVELOPER_DISABLED = 1 << 7;

    private static final String WIRELESS_KEY = "adb_wifi_enabled";
    private static final String USB_KEY = "adb_enabled";
    private static final String DEVELOPER_KEY = "development_settings_enabled";

    private WirelessDebuggingOperation() {}

    public static int selection(int settings, boolean enable, boolean disable, boolean allowWithoutDeveloper) {
        return settings | (enable ? ENABLE : 0) | (disable ? DISABLE : 0)
                | (allowWithoutDeveloper ? ALLOW_WITHOUT_DEVELOPER : 0);
    }

    /** Restore only the selected values that still match the ones written by the tile. */
    public static int restoration(int mask, int desired, int expected, boolean allowWithoutDeveloper) {
        return RESTORE | (mask << STATE_WIDTH) | desired | (expected << (2 * STATE_WIDTH))
                | (allowWithoutDeveloper ? ALLOW_WITHOUT_DEVELOPER : 0);
    }

    public static int before(int result) { return (result >> STATE_WIDTH) & STATE_BITS; }
    public static int after(int result) { return result & STATE_BITS; }

    /** Root can skip starting the helper when the public value proves no write is needed. */
    public static int preview(int request, int before) {
        int plan = plan(request, before);
        if (plan == NO_CYCLE_STATES || plan == DEVELOPER_DISABLED) return pack(before, before) | plan;
        return ((before ^ plan) & (plan >> STATE_WIDTH) & STATE_BITS) == 0
                ? pack(before, before) : NEEDS_WRITE;
    }

    public static int settings(int request) {
        return transact(request, new SettingsAccess() {
            @Override public int read() throws IOException { return readSettings(); }
            @Override public void write(int state, int changed) throws IOException { writeSettings(state, changed); }
        });
    }

    interface SettingsAccess {
        int read() throws IOException;
        void write(int state, int changed) throws IOException;
    }

    static int transact(int request, SettingsAccess settings) {
        if (request < READ || request >= (ALLOW_WITHOUT_DEVELOPER << 1)) return PrivilegedServer.FAILED;
        try {
            int before = settings.read();
            if (request == READ) return before;
            int plan = plan(request, before);
            if (plan == NO_CYCLE_STATES || plan == DEVELOPER_DISABLED) return pack(before, before) | plan;
            int mask = plan >> STATE_WIDTH;
            int desired = plan & STATE_BITS;
            int changed = (before ^ desired) & mask;
            if (changed == 0) return pack(before, before);
            int after;
            try {
                settings.write(desired, changed);
                after = settings.read();
            } catch (IOException ignored) {
                // A failed later write must restore the earlier writes as well.
                after = settings.read();
            }
            if ((after & mask) == (desired & mask)) return pack(before, after);
            int rollback = (after ^ before) & changed;
            settings.write(before, rollback);
            return PrivilegedServer.NOT_APPLIED;
        } catch (IOException e) {
            return PrivilegedServer.FAILED;
        }
    }

    private static int plan(int request, int before) {
        boolean allow = (request & ALLOW_WITHOUT_DEVELOPER) != 0;
        if ((request & RESTORE) != 0) {
            int expected = (request >> (2 * STATE_WIDTH)) & STATE_BITS;
            int mask = ((request >> STATE_WIDTH) & STATE_BITS) & ~(before ^ expected);
            int desired = request & STATE_BITS;
            if ((mask & WIRELESS) != 0 && (desired & WIRELESS) != 0 && (before & DEVELOPER) == 0
                    && (mask & desired & DEVELOPER) == 0 && !allow) return 0;
            return (mask << STATE_WIDTH) | desired;
        }
        boolean enable = (request & ENABLE) != 0;
        boolean disable = (request & DISABLE) != 0;
        if (!enable && !disable) return NO_CYCLE_STATES;
        int mask = request & STATE_BITS;
        boolean on = enable && (!disable || (before & WIRELESS) == 0);
        if (on && (before & DEVELOPER) == 0 && (mask & DEVELOPER) == 0 && !allow) return DEVELOPER_DISABLED;
        return (mask << STATE_WIDTH) | (on ? mask : 0);
    }

    private static int pack(int before, int after) { return (before << STATE_WIDTH) | after; }

    public static int port() {
        try {
            Class<?> manager = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "adb");
            Class<?> serviceType = Class.forName("android.debug.IAdbManager");
            Object service = Class.forName("android.debug.IAdbManager$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            int port = (int) serviceType.getMethod("getAdbWirelessPort").invoke(service);
            return port > 0 && port <= 65535 ? port : 0;
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return PrivilegedServer.UNSUPPORTED;
        } catch (InvocationTargetException e) {
            return e.getCause() instanceof SecurityException ? PrivilegedServer.DENIED : PrivilegedServer.FAILED;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return PrivilegedServer.FAILED;
        }
    }

    private static int readSettings() throws IOException {
        int state = 0;
        for (String entry : settingsCommand("list", "global").split("\\n")) {
            if (entry.equals(WIRELESS_KEY + "=1")) state |= WIRELESS;
            if (entry.equals(USB_KEY + "=1")) state |= USB;
            if (entry.equals(DEVELOPER_KEY + "=1")) state |= DEVELOPER;
        }
        return state;
    }

    private static void writeSettings(int state, int changed) throws IOException {
        boolean developer = (state & DEVELOPER) != 0;
        if (developer) writeIfChanged(state, changed, DEVELOPER, DEVELOPER_KEY);
        writeIfChanged(state, changed, WIRELESS, WIRELESS_KEY);
        writeIfChanged(state, changed, USB, USB_KEY);
        if (!developer) writeIfChanged(state, changed, DEVELOPER, DEVELOPER_KEY);
    }

    private static void writeIfChanged(int state, int changed, int bit, String key) throws IOException {
        if ((changed & bit) != 0) settingsCommand("put", "global", key, (state & bit) != 0 ? "1" : "0");
    }

    private static String settingsCommand(String... arguments) throws IOException {
        String[] command = new String[arguments.length + 2];
        command[0] = "/system/bin/cmd";
        command[1] = "settings";
        System.arraycopy(arguments, 0, command, 2, arguments.length);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) output.append(line).append('\n');
            if (process.waitFor() != 0) throw new IOException("Settings command failed");
            return output.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            process.destroy();
        }
    }
}
