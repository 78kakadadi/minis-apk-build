package io.github.ccch1mneyyy.dsh_app.runtime

object RustPortKernel {
    init {
        System.loadLibrary("dsh_port_kernel_android")
    }

    external fun nativeStart(port: Int, token: String): Int
    external fun nativeStop()
    external fun nativeHealth(): String
    external fun nativeInvoke(method: String, params: String): String
    external fun nativeVersion(): String
}
