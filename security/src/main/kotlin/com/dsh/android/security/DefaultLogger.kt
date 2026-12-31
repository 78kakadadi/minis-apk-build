package com.dsh.android.security

import com.dsh.android.core.DshJson
import com.dsh.android.core.Logger
import com.dsh.android.core.Redactor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.ArrayDeque

interface LogSink {
    fun write(line: String)
}

class FileLogSink(
    private val directory: File,
    private val maxBytes: Long = 10L * 1024L * 1024L,
    private val maxFiles: Int = 3
) : LogSink {
    private val file = File(directory, "dsh.log")

    init {
        if (!directory.exists()) {
            directory.mkdirs()
        }
    }

    @Synchronized
    override fun write(line: String) {
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        if (file.exists() && file.length() + bytes.size > maxBytes) {
            rotate()
        }
        file.appendBytes(bytes)
    }

    @Synchronized
    fun readAll(): List<String> {
        val result = mutableListOf<String>()
        for (index in maxFiles - 1 downTo 1) {
            val rotated = File(directory, "dsh.log.$index")
            if (rotated.exists()) {
                result.addAll(rotated.readLines())
            }
        }
        if (file.exists()) {
            result.addAll(file.readLines())
        }
        return result
    }

    private fun rotate() {
        val oldest = File(directory, "dsh.log.${maxFiles - 1}")
        if (oldest.exists()) {
            oldest.writeBytes(ByteArray(0))
            oldest.delete()
        }
        for (index in maxFiles - 2 downTo 1) {
            val source = File(directory, "dsh.log.$index")
            if (source.exists()) {
                val target = File(directory, "dsh.log.${index + 1}")
                if (target.exists()) {
                    target.delete()
                }
                source.renameTo(target)
            }
        }
        if (file.exists()) {
            val first = File(directory, "dsh.log.1")
            if (first.exists()) {
                first.delete()
            }
            file.renameTo(first)
        }
    }
}

@Serializable
private data class LogRecord(
    val level: String,
    val tag: String,
    val message: String,
    val fields: Map<String, String>,
    val timestamp: Long
)

class DefaultLogger(
    private val redactor: Redactor,
    private val sink: LogSink? = null,
    private val maxMemoryBytes: Int = 5 * 1024 * 1024,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : Logger {
    private val lines = ArrayDeque<String>()
    private var memoryBytes = 0

    @Synchronized
    override fun log(level: String, tag: String, message: String, fields: Map<String, String>) {
        val record = LogRecord(
            level = level,
            tag = tag,
            message = redactor.redact(message),
            fields = redactor.redactFields(fields),
            timestamp = clock()
        )
        val line = DshJson.instance.encodeToString(record)
        appendMemory(line)
        sink?.write(line)
    }

    @Synchronized
    override fun export(lines: Int, redacted: Boolean): String {
        val count = lines.coerceAtLeast(0)
        val snapshot = this.lines.toList().takeLast(count)
        val joined = snapshot.joinToString("\n")
        return if (redacted) redactor.redact(joined) else redactor.redact(joined)
    }

    private fun appendMemory(line: String) {
        val size = line.toByteArray(Charsets.UTF_8).size + 1
        lines.addLast(line)
        memoryBytes += size
        while (memoryBytes > maxMemoryBytes && lines.isNotEmpty()) {
            val removed = lines.removeFirst()
            memoryBytes -= removed.toByteArray(Charsets.UTF_8).size + 1
        }
    }
}
