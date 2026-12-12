package com.unimate.app.feature.transfer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

internal const val BackupLimit = 16 * 1024 * 1024
internal const val BackupSchema = 7
internal const val LegacyBackupSchema = 6
private const val MaxPasswordLength = 128
private val prefix = "UNIMATE-ENC1".toByteArray(Charsets.US_ASCII)

internal fun InputStream.readBounded(limit: Int = BackupLimit): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(output.size() + count <= limit) { "Backup exceeds the size limit." }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal fun checksum(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun writeArchive(manifest: JSONObject, data: ByteArray, password: CharArray?): ByteArray {
    require(data.size <= BackupLimit)
    require(password == null || password.size in 1..MaxPasswordLength)
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        for ((name, bytes) in listOf("manifest.json" to manifest.toString().toByteArray(), "records.json" to data)) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    val archive = output.toByteArray()
    val result = if (password == null) archive else {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val header = prefix + salt + nonce
        header + backupCipher(Cipher.ENCRYPT_MODE, password, salt, nonce, header).doFinal(archive)
    }
    require(result.size <= BackupLimit)
    return result
}

internal fun readArchive(bytes: ByteArray, password: CharArray?): Pair<JSONObject, ByteArray> {
    require(bytes.size in 1..BackupLimit)
    val encrypted = bytes.copyOfRange(0, minOf(bytes.size, prefix.size)).contentEquals(prefix)
    val archive = if (!encrypted) bytes else {
        require(bytes.size >= prefix.size + 44 && password != null && password.size in 1..MaxPasswordLength) { "A backup password is required." }
        val header = bytes.copyOfRange(0, prefix.size + 28)
        backupCipher(Cipher.DECRYPT_MODE, requireNotNull(password), header.copyOfRange(prefix.size, prefix.size + 16),
            header.takeLast(12).toByteArray(), header).doFinal(bytes, header.size, bytes.size - header.size)
    }
    val parts = mutableMapOf<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            require(entry.name in setOf("manifest.json", "records.json") && entry.name !in parts && !entry.isDirectory) {
                "Unexpected or duplicate backup entry."
            }
            parts[entry.name] = zip.readBounded(if (entry.name == "manifest.json") 16_384 else BackupLimit)
            zip.closeEntry()
        }
    }
    val manifest = parseBackupObject(requireNotNull(parts["manifest.json"]))
    val records = requireNotNull(parts["records.json"])
    require(manifest.getInt("format") == 1 && manifest.getInt("schema") in LegacyBackupSchema..BackupSchema) {
        "Unsupported backup format or schema."
    }
    require(manifest.getLong("created") > 0 && manifest.getString("appVersion").isNotBlank())
    require(manifest.getString("encryption") == if (encrypted) "AES-256-GCM/PBKDF2-SHA256" else "none")
    require(manifest.getString("sha256") == checksum(records)) { "Backup checksum does not match." }
    return manifest to records
}

internal fun parseBackupObject(bytes: ByteArray): JSONObject {
    val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    requireBoundedJson(text)
    return JSONObject(text)
}

/** Check nesting before the platform parser recurses into untrusted archive data. */
internal fun requireBoundedJson(text: String, maxDepth: Int = 32) {
    val brackets = ArrayDeque<Char>()
    var quote: Char? = null
    var escaped = false
    for (char in text) {
        if (quote != null) {
            if (escaped) escaped = false
            else if (char == '\\') escaped = true
            else if (char == quote) quote = null
        } else when (char) {
            '"' -> quote = char
            '\'', '/', '#', '\\' -> error("Invalid backup JSON syntax.")
            '{', '[' -> {
                require(brackets.size < maxDepth) { "Backup JSON nesting is too deep." }
                brackets.addLast(char)
            }
            '}', ']' -> require(brackets.removeLastOrNull() == if (char == '}') '{' else '[') {
                "Invalid backup JSON structure."
            }
        }
    }
    require(quote == null && brackets.isEmpty()) { "Incomplete backup JSON." }
}

private fun backupCipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray, header: ByteArray): Cipher {
    val spec = PBEKeySpec(password, salt, 600_000, 256)
    val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
    finally { spec.clearPassword() }
    return try {
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(header)
        }
    } finally { key.fill(0) }
}
