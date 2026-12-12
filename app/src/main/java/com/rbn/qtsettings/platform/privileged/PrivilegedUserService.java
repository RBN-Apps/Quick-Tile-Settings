package com.rbn.qtsettings.platform.privileged;

/** Created reflectively by Shizuku, never exported as an Android service. */
public final class PrivilegedUserService extends IPrivilegedService.Stub {
    public PrivilegedUserService() {}

    @Override public int execute(String operation, int argument) {
        return PrivilegedServer.execute(operation, argument);
    }

    @Override public void destroy() {
        System.exit(0);
    }
}
