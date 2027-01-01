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
    public static final int MASK_SHIFT = 3;

    private static final String WIRELESS_KEY = "adb_wifi_enabled";
    private static final String USB_KEY = "adb_enabled";
    private static final String DEVELOPER_KEY = "development_settings_enabled";

    private WirelessDebuggingOperation() {}

    public static int settings(int request) {
        if (request < READ || request > ((STATE_BITS << MASK_SHIFT) | STATE_BITS)) {
            return PrivilegedServer.FAILED;
        }
        try {
            int before = readSettings();
            if (request == READ) return before;
            int mask = request >> MASK_SHIFT;
            int desired = request & STATE_BITS;
            int changed = (before ^ desired) & mask;
            if (changed == 0) return before;
            try {
                writeSettings(desired, changed);
                int after = readSettings();
                if ((after & mask) == (desired & mask)) return after;
            } catch (IOException ignored) {
                // A failed later write must restore the earlier writes as well.
            }
            int rollback = (readSettings() ^ before) & changed;
            writeSettings(before, rollback);
            return PrivilegedServer.NOT_APPLIED;
        } catch (IOException e) {
            return PrivilegedServer.FAILED;
        }
    }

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
