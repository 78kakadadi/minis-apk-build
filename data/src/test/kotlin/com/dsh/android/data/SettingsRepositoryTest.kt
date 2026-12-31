package com.dsh.android.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsRepositoryTest {
    @Test
    fun updateExportAndImportSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = SettingsRepositoryImpl(context)
        val initial = repository.observeSettings().first()
        assertEquals("material3", initial.skin)
        repository.update { current ->
            current.copy(skin = "glass", dynamicColor = false, sandboxEnabled = false)
        }
        val updated = repository.observeSettings().first()
        assertEquals("glass", updated.skin)
        assertEquals(false, updated.dynamicColor)
        assertEquals(false, updated.sandboxEnabled)
        val exported = repository.exportRedacted()
        assertTrue(exported.contains("glass"))
        val importJson = """{"skin":"material3","dynamicColor":true,"reducedTransparency":false,""" +
            """"logLevel":"DEBUG","startupMode":"REMOTE_FIRST","localEngineMode":"COMPAT",""" +
            """"engineNotificationEnabled":true,"sandboxEnabled":true}"""
        val importResult = repository.import(importJson)
        assertTrue(importResult.isSuccess)
        val imported = repository.observeSettings().first()
        assertEquals("material3", imported.skin)
        assertEquals("DEBUG", imported.logLevel)
    }

    @Test
    fun sandboxGrantsPersistInSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val grants = SandboxGrantRepositoryImpl(context)
        grants.grant("session.read")
        grants.grant("session.write")
        grants.revoke("session.read")
        assertEquals(setOf("session.write"), grants.observeGrants().first())
    }
}
