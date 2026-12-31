package com.dsh.android.sandbox;

import com.dsh.android.sandbox.CapabilityStatus;
import com.dsh.android.sandbox.ISandboxStreamCallback;
import com.dsh.android.sandbox.SandboxInfo;
import com.dsh.android.sandbox.SandboxRequest;
import com.dsh.android.sandbox.SandboxResult;
import com.dsh.android.sandbox.SandboxStats;

interface ISandboxService {
    SandboxInfo handshake(String hostProtocolVersion);
    SandboxResult invoke(in SandboxRequest request);
    void stream(in SandboxRequest request, ISandboxStreamCallback callback);
    void cancel(String taskId);
    List<CapabilityStatus> capabilities();
    void grant(String capability);
    void revoke(String capability);
    SandboxStats stats();
    void shutdown();
}
