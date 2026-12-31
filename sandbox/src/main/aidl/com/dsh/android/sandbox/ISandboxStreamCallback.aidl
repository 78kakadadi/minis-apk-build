package com.dsh.android.sandbox;

import com.dsh.android.sandbox.SandboxChunk;
import com.dsh.android.sandbox.SandboxError;

interface ISandboxStreamCallback {
    void onChunk(in SandboxChunk chunk);
    void onError(in SandboxError error);
}
