package com.rbn.qtsettings.platform.privileged;

interface IPrivilegedService {
    int execute(String operation, int argument) = 0;
    // Shizuku's reserved user-service destruction transaction.
    void destroy() = 16777114;
}
