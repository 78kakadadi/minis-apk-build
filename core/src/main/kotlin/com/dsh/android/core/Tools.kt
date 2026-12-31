package com.dsh.android.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

data class ToolCall(val id: ToolCallId, val name: String, val argumentsJson: String)

data class ToolResult(
    val callId: ToolCallId,
    val contentJson: String,
    val isError: Boolean,
    val errorCode: String? = null,
    val durationMs: Long
)

data class ToolContext(
    val sessionId: SessionId? = null,
    val messageId: MessageId? = null
)

interface Tool {
    val schema: ToolSchema

    suspend fun execute(call: ToolCall, context: ToolContext): ToolResult
}

interface ToolRegistry {
    fun register(tool: Tool)

    fun lookup(name: String): Tool?

    fun list(): List<ToolSchema>
}

class InMemoryToolRegistry : ToolRegistry {
    private val tools = linkedMapOf<String, Tool>()

    @Synchronized
    override fun register(tool: Tool) {
        require(tool.schema.name.isNotBlank()) { "tool name must not be blank" }
        tools[tool.schema.name] = tool
    }

    @Synchronized
    override fun lookup(name: String): Tool? = tools[name]

    @Synchronized
    override fun list(): List<ToolSchema> = tools.values.map { it.schema }
}

data class ToolPolicy(
    val timeoutMs: Long = 60_000L,
    val maxAttempts: Int = 3,
    val backoffBaseMs: Long = 1_000L,
    val backoffMaxMs: Long = 8_000L,
    val confirmRequired: Boolean = false
)

sealed interface ToolOutcome {
    data class Success(val result: ToolResult) : ToolOutcome

    data class Failure(val error: AppError, val attempts: Int) : ToolOutcome

    data object Denied : ToolOutcome
}

interface ToolExecutor {
    suspend fun execute(
        call: ToolCall,
        policy: ToolPolicy = ToolPolicy(),
        confirm: (suspend (ToolSchema) -> Boolean)? = null
    ): ToolOutcome
}

interface RetryPolicy {
    fun nextDelayMs(attempt: Int): Long?
}

class ExponentialBackoffRetryPolicy(
    private val maxAttempts: Int = 3,
    private val baseMs: Long = 1_000L,
    private val maxMs: Long = 8_000L,
    private val jitterRatio: Double = 0.2,
    private val random: Random = Random(42)
) : RetryPolicy {
    override fun nextDelayMs(attempt: Int): Long? {
        if (attempt >= maxAttempts) {
            return null
        }
        val exponent = (attempt - 1).coerceAtLeast(0)
        val raw = baseMs * (1L shl exponent.coerceAtMost(20))
        val capped = minOf(raw, maxMs)
        val jitter = (capped * jitterRatio * (random.nextDouble() * 2.0 - 1.0)).toLong()
        return (capped + jitter).coerceAtLeast(0L)
    }
}

interface CircuitBreaker {
    fun allow(): Boolean

    fun recordSuccess()

    fun recordFailure()
}

class DefaultCircuitBreaker(
    private val failureThreshold: Int = 5,
    private val openDurationMs: Long = 30_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : CircuitBreaker {
    private var failures = 0
    private var openedAt = -1L
    private var halfOpen = false

    @Synchronized
    override fun allow(): Boolean {
        if (openedAt < 0L) {
            return true
        }
        if (clock() - openedAt >= openDurationMs) {
            halfOpen = true
            return true
        }
        return false
    }

    @Synchronized
    override fun recordSuccess() {
        failures = 0
        openedAt = -1L
        halfOpen = false
    }

    @Synchronized
    override fun recordFailure() {
        if (halfOpen) {
            openedAt = clock()
            halfOpen = false
            failures = failureThreshold
            return
        }
        failures++
        if (failures >= failureThreshold) {
            openedAt = clock()
        }
    }
}

class DefaultToolExecutor(
    private val registry: ToolRegistry,
    private val retryPolicyFactory: (ToolPolicy) -> RetryPolicy = {
        ExponentialBackoffRetryPolicy(it.maxAttempts, it.backoffBaseMs, it.backoffMaxMs)
    },
    private val breakerFactory: () -> CircuitBreaker = { DefaultCircuitBreaker() },
    private val breakers: MutableMap<String, CircuitBreaker> = ConcurrentHashMap(),
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ToolExecutor {
    override suspend fun execute(
        call: ToolCall,
        policy: ToolPolicy,
        confirm: (suspend (ToolSchema) -> Boolean)?
    ): ToolOutcome {
        val tool = registry.lookup(call.name)
            ?: return ToolOutcome.Failure(AppErrors.of(ErrorCodes.TOOL_NOT_FOUND, "tool not found: ${call.name}"), 0)
        if (tool.schema.risk != ToolRisk.SAFE) {
            if (confirm == null) {
                return ToolOutcome.Denied
            }
            if (!confirm(tool.schema)) {
                return ToolOutcome.Denied
            }
        }
        val breaker = breakers.computeIfAbsent(call.name) { breakerFactory() }
        val retry = retryPolicyFactory(policy)
        var attempts = 0
        var lastError: AppError? = null
        while (attempts < policy.maxAttempts) {
            if (!breaker.allow()) {
                return ToolOutcome.Failure(AppErrors.of(ErrorCodes.TOOL_CIRCUIT_OPEN, "circuit open for ${call.name}"), attempts)
            }
            attempts++
            val start = clock()
            try {
                val result = withTimeout(policy.timeoutMs) {
                    tool.execute(call, ToolContext())
                }
                if (result.isError) {
                    val code = result.errorCode ?: ErrorCodes.TOOL_EXECUTION_FAILED
                    val error = AppErrors.of(code, result.contentJson)
                    breaker.recordFailure()
                    lastError = error
                    if (code !in ErrorCodes.retriableCodes) {
                        return ToolOutcome.Failure(error, attempts)
                    }
                } else {
                    breaker.recordSuccess()
                    val duration = if (result.durationMs > 0L) result.durationMs else clock() - start
                    return ToolOutcome.Success(result.copy(durationMs = duration))
                }
            } catch (timeout: TimeoutCancellationException) {
                breaker.recordFailure()
                lastError = AppErrors.of(ErrorCodes.TOOL_TIMEOUT, "tool timeout: ${call.name}")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                breaker.recordFailure()
                lastError = AppErrors.of(ErrorCodes.TOOL_EXECUTION_FAILED, error.message ?: "tool failed")
            }
            if (attempts < policy.maxAttempts) {
                val wait = retry.nextDelayMs(attempts) ?: 0L
                if (wait > 0L) {
                    delayFn(wait)
                }
            }
        }
        return ToolOutcome.Failure(
            lastError ?: AppErrors.of(ErrorCodes.RETRY_EXHAUSTED, "tool retries exhausted"),
            attempts
        )
    }
}

class JsonSchemaBuilder {
    fun obj(block: ObjectSchemaBuilder.() -> Unit): JsonSchema = ObjectSchemaBuilder().apply(block).build()
}

class ObjectSchemaBuilder {
    private val properties = linkedMapOf<String, JsonSchema>()
    private val requiredFields = mutableListOf<String>()

    fun string(name: String, description: String? = null, required: Boolean = false, enum: List<String> = emptyList()) {
        add(
            name,
            JsonSchema(type = "string", description = description, enumValues = enum),
            required
        )
    }

    fun number(name: String, description: String? = null, required: Boolean = false) {
        add(name, JsonSchema(type = "number", description = description), required)
    }

    fun boolean(name: String, description: String? = null, required: Boolean = false) {
        add(name, JsonSchema(type = "boolean", description = description), required)
    }

    fun array(name: String, items: JsonSchema, description: String? = null, required: Boolean = false) {
        add(name, JsonSchema(type = "array", items = items, description = description), required)
    }

    private fun add(name: String, schema: JsonSchema, required: Boolean) {
        require(name.isNotBlank()) { "property name must not be blank" }
        properties[name] = schema
        if (required) {
            requiredFields.add(name)
        }
    }

    fun build(): JsonSchema = JsonSchema(
        type = "object",
        properties = properties.toMap(),
        required = requiredFields.toList(),
        additionalProperties = false
    )
}
