package com.originglass.blur;

interface IShellService {
    void destroy() = 16777114;
    String exec(String command) = 1;
    int getUid() = 2;
    byte[] captureScreenRaw(int scaleDivisor) = 3;
    String readSettingsDump(String namespaceName) = 4;
    String readPropsFiltered() = 5;
}
