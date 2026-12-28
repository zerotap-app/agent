package com.inscode.zerotap.agent.aidl;

interface IAgentCallback {
    void onScreenChanged(String screenStateJson);
    void onActionCompleted(String resultJson);
    void onError(String errorJson);
}
