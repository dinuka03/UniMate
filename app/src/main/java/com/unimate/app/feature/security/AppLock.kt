package com.unimate.app.feature.security

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun isLockExpired(backgroundAt: Long?, now: Long, timeoutMinutes: Int): Boolean =
    backgroundAt == null || now < backgroundAt || now - backgroundAt >= timeoutMinutes * 60_000L

internal fun failedPinDelay(failures: Int): Long =
    if (failures < 5) 0L else 30_000L shl (failures - 5).coerceAtMost(5)

internal fun pinDelayAfterRestart(savedBoot: Int, currentBoot: Int, delay: Long, until: Long, elapsed: Long): Long =
    if (savedBoot == currentBoot && currentBoot >= 0) (until - elapsed).coerceIn(0L, delay) else delay

class AppLock(private val context: Context) {
    private val store = context.getSharedPreferences("device_app_lock", Context.MODE_PRIVATE)
    val enabled get() = store.contains("verifier")
    val timeout get() = store.getInt("timeout", 0)
    private var inFlight = false
    private var fallbackDeadline: Long? = null

    private fun bootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
    private var authenticated = false
    private var backgroundAt: Long? = null

    fun onStart(): Boolean {
        if (!enabled) return true
        if (backgroundAt != null && isLockExpired(backgroundAt, SystemClock.elapsedRealtime(), timeout)) authenticated = false
        backgroundAt = null
        return authenticated
    }

    fun onStop() { backgroundAt = SystemClock.elapsedRealtime() }
    fun acceptAuthentication() {
        authenticated = true
        backgroundAt = null
    }

    suspend fun configure(pin: CharArray, minutes: Int) = withContext(Dispatchers.Default) {
        require(context.getSystemService(KeyguardManager::class.java).isDeviceSecure)
        require(pin.size in 6..12 && pin.all { it in '0'..'9' } && minutes in listOf(0, 1, 5, 15))
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val digest = derive(pin, salt)
        try {
            check(store.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("verifier", Base64.encodeToString(digest, Base64.NO_WRAP)).putInt("timeout", minutes)
                .remove("failures").remove("lockedUntil").remove("lockedUntilElapsed").remove("lockBoot").commit())
            fallbackDeadline = null
        } finally { digest.fill(0) }
    }

    suspend fun verify(pin: CharArray): Boolean {
        if (!enabled || inFlight || pin.size !in 6..12 || pin.any { it !in '0'..'9' }) return false
        inFlight = true
        try {
            return withContext(Dispatchers.Default) {
                val boot = bootCount()
                val elapsed = SystemClock.elapsedRealtime()
                val delay = failedPinDelay(store.getInt("failures", 0))
                val savedBoot = store.getInt("lockBoot", -1)
                if (delay > 0) {
                    val remaining = if (boot < 0) {
                        val deadline = fallbackDeadline ?: (elapsed + delay).also { fallbackDeadline = it }
                        (deadline - elapsed).coerceAtLeast(0L)
                    } else pinDelayAfterRestart(savedBoot, boot, delay, store.getLong("lockedUntilElapsed", 0L), elapsed)
                    if (remaining > 0) {
                        if (boot >= 0 && savedBoot != boot) check(store.edit().putInt("lockBoot", boot)
                            .putLong("lockedUntilElapsed", elapsed + remaining).remove("lockedUntil").commit())
                        return@withContext false
                    }
                }
                val salt = Base64.decode(requireNotNull(store.getString("salt", null)), Base64.NO_WRAP)
                val expected = Base64.decode(requireNotNull(store.getString("verifier", null)), Base64.NO_WRAP)
                val actual = derive(pin, salt)
                val valid = try { MessageDigest.isEqual(expected, actual) }
                    finally { expected.fill(0); actual.fill(0) }
                val fails = if (valid) 0 else (store.getInt("failures", 0) + 1).coerceAtMost(20)
                val nextDelay = failedPinDelay(fails)
                val deadline = SystemClock.elapsedRealtime() + nextDelay
                fallbackDeadline = deadline
                check(store.edit().putInt("failures", fails).putInt("lockBoot", boot)
                    .putLong("lockedUntilElapsed", deadline).remove("lockedUntil").commit())
                valid
            }
        } finally { inFlight = false }
    }

    fun disable() {
        check(authenticated)
        check(store.edit().clear().commit())
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, 600_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
}
