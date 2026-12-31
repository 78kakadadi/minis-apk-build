package com.dsh.android.security

import com.dsh.android.core.CryptoBox
import com.dsh.android.core.ErrorCodes
import com.dsh.android.core.SecretException
import com.dsh.android.core.SecretStore
import java.io.File

class SecretStoreImpl(
    private val secretsDir: File,
    private val cryptoBox: CryptoBox
) : SecretStore {
    init {
        if (!secretsDir.exists()) {
            secretsDir.mkdirs()
        }
    }

    override suspend fun put(alias: String, secret: String): Result<Unit> = runCatching {
        validateAlias(alias)
        val encrypted = cryptoBox.encrypt(secret.toByteArray(Charsets.UTF_8), alias)
        fileFor(alias).writeBytes(encrypted)
    }

    override suspend fun resolve(alias: String): Result<String> = runCatching {
        validateAlias(alias)
        val file = fileFor(alias)
        if (!file.exists()) {
            throw SecretException(ErrorCodes.API_KEY_MISSING, "secret not found")
        }
        val plain = cryptoBox.decrypt(file.readBytes(), alias)
        String(plain, Charsets.UTF_8)
    }

    override suspend fun delete(alias: String): Result<Unit> = runCatching {
        validateAlias(alias)
        val file = fileFor(alias)
        if (file.exists()) {
            val length = file.length()
            file.writeBytes(ByteArray(length.toInt()))
            file.delete()
        }
        if (cryptoBox.keyExists(alias)) {
            cryptoBox.deleteKey(alias)
        }
    }

    override suspend fun listAliases(): List<String> =
        secretsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(SUFFIX) }
            ?.map { it.name.removeSuffix(SUFFIX) }
            ?.sorted()
            ?: emptyList()

    override fun mask(secret: String): String {
        if (secret.isEmpty()) {
            return ""
        }
        val visible = if (secret.length > 4) secret.takeLast(4) else ""
        return "••••••••$visible"
    }

    private fun fileFor(alias: String): File = File(secretsDir, alias + SUFFIX)

    private fun validateAlias(alias: String) {
        if (!ALIAS_PATTERN.matches(alias)) {
            throw SecretException(ErrorCodes.INPUT_INVALID, "invalid alias")
        }
    }

    private companion object {
        const val SUFFIX = ".enc"
        val ALIAS_PATTERN = Regex("^[a-zA-Z0-9._-]{1,64}$")
    }
}
