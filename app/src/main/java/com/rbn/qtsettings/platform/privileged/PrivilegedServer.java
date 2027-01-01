package com.rbn.qtsettings.platform.privileged;

import com.rbn.qtsettings.platform.wifiscan.ScanThrottleOperation;
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;

/**
 * The privileged side, shared by both methods: app_process under root runs {@link #main}, a Shizuku
 * UserService calls {@link #execute}. This switch is the allow list. A new privileged tile adds its
 * operation here and nowhere else, so neither path can be talked into running anything else.
 */
public final class PrivilegedServer {
    public static final int UNSUPPORTED = -1;
    public static final int DENIED = -2;
    public static final int FAILED = -3;
    public static final int NOT_APPLIED = -4;
    public static final String OUTPUT_PREFIX = "QT_PRIVILEGED=";
    /**
     * Feature-independent access check: changes nothing and answers {@link #PROBE_GRANTED} only
     * when this process really runs as root or shell. Values mirror the domain's ACCESS_PROBE.
     */
    public static final String ACCESS_PROBE = "access_probe";
    public static final int PROBE_GRANTED = 1;

    private PrivilegedServer() {}

    /** Non-negative results belong to the operation; negative ones are the codes above. */
    public static int execute(String operation, int argument) {
        if (ACCESS_PROBE.equals(operation)) return probe();
        if (ScanThrottleOperation.ID.equals(operation)) return ScanThrottleOperation.execute(argument);
        if (WirelessDebuggingOperation.SETTINGS.equals(operation)) return WirelessDebuggingOperation.settings(argument);
        if (WirelessDebuggingOperation.PORT.equals(operation)) return WirelessDebuggingOperation.port();
        return UNSUPPORTED;
    }

    /** An app-uid process (su that silently dropped privileges, for example) is no access. */
    private static int probe() {
        int uid = android.os.Process.myUid();
        return uid == android.os.Process.ROOT_UID || uid == android.os.Process.SHELL_UID ? PROBE_GRANTED : DENIED;
    }

    /** Kept by R8; the root process loads this class directly from the installed APK. */
    public static void main(String[] args) {
        serve(System.in, System.out);
        System.exit(0);
    }

    /**
     * Answers one request per input line until the input closes, which the app does when it is
     * done and the system does when the app dies. Starting this VM takes about a second, a request
     * a few milliseconds, so one process answers them all.
     */
    static void serve(InputStream input, PrintStream output) {
        BufferedReader requests = new BufferedReader(new InputStreamReader(input));
        try {
            String request;
            while ((request = requests.readLine()) != null) {
                output.println(OUTPUT_PREFIX + answer(request));
                output.flush();
            }
        } catch (IOException e) {
            // Same as a closed input: nobody is left to answer.
        }
    }

    /** One request is "operation argument"; anything else fails without running anything. */
    private static int answer(String request) {
        String[] parts = request.split(" ", -1);
        if (parts.length != 2) return FAILED;
        try {
            return execute(parts[0], Integer.parseInt(parts[1]));
        } catch (RuntimeException e) {
            // Also a malformed number. One failed request must not end the helper for the next.
            return FAILED;
        }
    }
}
