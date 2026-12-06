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
        require(bytes.size >= prefix.size + 44 && password != null && password.isNotEmpty()) { "A backup password is required." }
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
    val manifest = JSONObject(requireNotNull(parts["manifest.json"]).toString(Charsets.UTF_8))
    val records = requireNotNull(parts["records.json"])
    require(manifest.getInt("format") == 1 && manifest.getInt("schema") == 6) { "Unsupported backup format or schema." }
    require(manifest.getLong("created") > 0 && manifest.getString("appVersion").isNotBlank())
    require(manifest.getString("encryption") == if (encrypted) "AES-256-GCM/PBKDF2-SHA256" else "none")
    require(manifest.getString("sha256") == checksum(records)) { "Backup checksum does not match." }
    return manifest to records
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
