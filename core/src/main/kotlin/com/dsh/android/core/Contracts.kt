package com.dsh.android.core

import kotlinx.coroutines.flow.Flow

class SecretException(val code: String, message: String, cause: Throwable? = null) : Exception(message, cause)

interface CryptoBox {
    fun encrypt(plain: ByteArray, alias: String): ByteArray

    fun decrypt(cipher: ByteArray, alias: String): ByteArray

    fun deleteKey(alias: String)

    fun keyExists(alias: String): Boolean
}

interface SecretStore {
    suspend fun put(alias: String, secret: String): Result<Unit>

    suspend fun resolve(alias: String): Result<String>

    suspend fun delete(alias: String): Result<Unit>

    suspend fun listAliases(): List<String>

    fun mask(secret: String): String
}

interface Redactor {
    fun redact(text: String): String

    fun redactFields(fields: Map<String, String>): Map<String, String>
}

interface Logger {
    fun log(level: String, tag: String, message: String, fields: Map<String, String> = emptyMap())

    fun export(lines: Int, redacted: Boolean = true): String
}

interface ConfigRepository {
    fun observeSettings(): Flow<Settings>

    suspend fun update(transform: (Settings) -> Settings)

    suspend fun exportRedacted(): String

    suspend fun import(json: String): Result<Unit>
}

interface StartupTrace {
    fun mark(name: String, status: String = "ok", detail: String? = null)

    fun snapshot(): List<StartupMark>

    fun reset()
}

class DefaultStartupTrace(
    private val startMillis: Long = System.currentTimeMillis(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) : StartupTrace {
    private val marks = mutableListOf<StartupMark>()

    @Synchronized
    override fun mark(name: String, status: String, detail: String?) {
        val now = clock()
        val offset = (now - startMillis).coerceAtLeast(0L)
        if (marks.isNotEmpty()) {
            val lastIndex = marks.lastIndex
            val last = marks[lastIndex]
            if (last.durationMs == null) {
                marks[lastIndex] = last.copy(durationMs = (offset - last.startOffsetMs).coerceAtLeast(0L))
            }
        }
        marks.add(StartupMark(name = name, startOffsetMs = offset, durationMs = null, status = status, detail = detail))
    }

    @Synchronized
    override fun snapshot(): List<StartupMark> {
        val now = clock()
        val offset = (now - startMillis).coerceAtLeast(0L)
        return marks.mapIndexed { index, mark ->
            if (index == marks.lastIndex && mark.durationMs == null) {
                mark.copy(durationMs = (offset - mark.startOffsetMs).coerceAtLeast(0L))
            } else {
                mark
            }
        }
    }

    @Synchronized
    override fun reset() {
        marks.clear()
    }
}

interface SandboxGrantRepository {
    fun observeGrants(): Flow<Set<String>>

    suspend fun grant(capability: String)

    suspend fun revoke(capability: String)
}

class DshMappingUnavailableException :
    IllegalStateException("DSH protocol mapping unavailable: protocol fields are TBD")

interface DshMapper {
    val protocolVersion: String

    fun sessionToDsh(session: Session): String

    fun sessionFromDsh(raw: String): Result<Session>

    fun messageToDsh(message: Message): String

    fun messageFromDsh(raw: String): Result<Message>

    fun eventToDsh(event: StreamEvent): String

    fun eventFromDsh(raw: String): Result<StreamEvent>

    fun toolSchemaToDsh(schema: ToolSchema): String

    fun toolSchemaFromDsh(raw: String): Result<ToolSchema>

    fun errorToDsh(error: AppError): String

    fun errorFromDsh(raw: String): Result<AppError>
}

class TbdDshMapper : DshMapper {
    override val protocolVersion: String = "0.0.0-tbd"

    override fun sessionToDsh(session: Session): String = throw DshMappingUnavailableException()

    override fun sessionFromDsh(raw: String): Result<Session> = Result.failure(DshMappingUnavailableException())

    override fun messageToDsh(message: Message): String = throw DshMappingUnavailableException()

    override fun messageFromDsh(raw: String): Result<Message> = Result.failure(DshMappingUnavailableException())

    override fun eventToDsh(event: StreamEvent): String = throw DshMappingUnavailableException()

    override fun eventFromDsh(raw: String): Result<StreamEvent> = Result.failure(DshMappingUnavailableException())

    override fun toolSchemaToDsh(schema: ToolSchema): String = throw DshMappingUnavailableException()

    override fun toolSchemaFromDsh(raw: String): Result<ToolSchema> = Result.failure(DshMappingUnavailableException())

    override fun errorToDsh(error: AppError): String = throw DshMappingUnavailableException()

    override fun errorFromDsh(raw: String): Result<AppError> = Result.failure(DshMappingUnavailableException())
}
