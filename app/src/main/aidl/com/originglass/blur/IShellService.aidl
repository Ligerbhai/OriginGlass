package com.originglass.blur;

interface IShellService {
    void destroy() = 16777114;
    String exec(String command) = 1;
    int getUid() = 2;
    String readSettingsDump(String namespaceName) = 3;
    String readPropsFiltered() = 4;
}
