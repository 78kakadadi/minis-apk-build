package com.dsh.android.ui.theme

enum class DshSkin(val id: String, val legacy08: Boolean) {
    DSHGO("dshgo", false),
    MATERIAL3("m3", true),
    GLASS("glass", true);

    companion object {
        fun fromId(id: String): DshSkin = entries.firstOrNull { it.id == id } ?: DSHGO
    }
}
