package com.dsh.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.dataStore
import com.dsh.android.core.ConfigRepository
import com.dsh.android.core.DshJson
import com.dsh.android.core.SandboxGrantRepository
import com.dsh.android.core.Settings
import com.dsh.android.data.settings.SettingsProto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import java.io.InputStream
import java.io.OutputStream

object SettingsSerializer : Serializer<SettingsProto> {
    override val defaultValue: SettingsProto = SettingsProto.getDefaultInstance()

    override suspend fun readFrom(input: InputStream): SettingsProto = try {
        SettingsProto.parseFrom(input)
    } catch (error: Exception) {
        throw androidx.datastore.core.CorruptionException("invalid settings proto", error)
    }

    override suspend fun writeTo(t: SettingsProto, output: OutputStream) {
        t.writeTo(output)
    }
}

private val Context.settingsStore: DataStore<SettingsProto> by dataStore(
    fileName = "settings.pb",
    serializer = SettingsSerializer
)

fun SettingsProto.toSettings(): Settings {
    if (this == SettingsProto.getDefaultInstance()) {
        return Settings()
    }
    return Settings(
        skin = skin.ifEmpty { "material3" },
        dynamicColor = dynamicColor,
        reducedTransparency = reducedTransparency,
        logLevel = logLevel.ifEmpty { "INFO" },
        startupMode = startupMode.ifEmpty { "REMOTE_FIRST" },
        localEngineMode = localEngineMode.ifEmpty { "COMPAT" },
        engineNotificationEnabled = engineNotificationEnabled,
        sandboxEnabled = sandboxEnabled
    )
}

fun Settings.toProto(existing: SettingsProto): SettingsProto = existing.toBuilder()
    .setSkin(skin)
    .setDynamicColor(dynamicColor)
    .setReducedTransparency(reducedTransparency)
    .setLogLevel(logLevel)
    .setStartupMode(startupMode)
    .setLocalEngineMode(localEngineMode)
    .setEngineNotificationEnabled(engineNotificationEnabled)
    .setSandboxEnabled(sandboxEnabled)
    .build()

class SettingsRepositoryImpl(private val context: Context) : ConfigRepository {
    override fun observeSettings(): Flow<Settings> = context.settingsStore.data.map { it.toSettings() }

    override suspend fun update(transform: (Settings) -> Settings) {
        context.settingsStore.updateData { current -> transform(current.toSettings()).toProto(current) }
    }

    override suspend fun exportRedacted(): String =
        DshJson.instance.encodeToString(context.settingsStore.data.first().toSettings())

    override suspend fun import(json: String): Result<Unit> = runCatching {
        val decoded = DshJson.instance.decodeFromString<Settings>(json)
        update { decoded }
    }
}

class SandboxGrantRepositoryImpl(private val context: Context) : SandboxGrantRepository {
    override fun observeGrants(): Flow<Set<String>> = context.settingsStore.data.map { it.sandboxGrantsList.toSet() }

    override suspend fun grant(capability: String) {
        context.settingsStore.updateData { current ->
            val updated = (current.sandboxGrantsList + capability).distinct()
            current.toBuilder().clearSandboxGrants().addAllSandboxGrants(updated).build()
        }
    }

    override suspend fun revoke(capability: String) {
        context.settingsStore.updateData { current ->
            val updated = current.sandboxGrantsList.filter { it != capability }
            current.toBuilder().clearSandboxGrants().addAllSandboxGrants(updated).build()
        }
    }
}
