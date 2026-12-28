package com.inscode.zerotap.agent.aidl;

import com.inscode.zerotap.agent.aidl.IAgentCallback;

interface IZeroTapAgent {
    boolean isReady();
    String getServerInfo();
    String listTools();
    String callTool(String requestJson);
    String getScreenState();
    void registerCallback(IAgentCallback callback);
    void unregisterCallback(IAgentCallback callback);
}
