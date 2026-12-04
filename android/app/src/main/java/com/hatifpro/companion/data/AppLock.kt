package com.hatifpro.companion.data

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Per-phone app lock. The PIN itself is never stored: only a salted PBKDF2 hash.
 * Fingerprint unlock is done by Android (BiometricPrompt); the app never sees the fingerprint.
 */
class AppLock(context: Context) {
    private val p = context.getSharedPreferences("hp_lock", Context.MODE_PRIVATE)

    /** True while the lock screen must cover the app. Starts locked on every cold start. */
    var locked by mutableStateOf(true)

    private var backgroundAt = 0L

    /** Compose state (not a plain prefs read) so the screen switches as soon as the PIN is saved. */
    var hasPin by mutableStateOf(p.getString("hash", null) != null)
        private set
    val pinLength: Int get() = p.getInt("len", 0)

    private var bioState by mutableStateOf(p.getBoolean("bio", false))
    var biometric: Boolean
        get() = bioState
        set(v) { bioState = v; p.edit().putBoolean("bio", v).apply() }

    /** Seconds in the background before locking again (0 = immediately). */
    var timeoutSec: Int
        get() = p.getInt("timeout", 60)
        set(v) { p.edit().putInt("timeout", v).apply() }

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.edit()
            .putString("salt", b64(salt))
            .putString("hash", b64(hash(pin, salt)))
            .putInt("len", pin.length)
            .putInt("fails", 0)
            .putLong("until", 0)
            .commit()
        hasPin = true
        locked = false
    }

    /** Checks the PIN; counts failures and imposes a growing wait after 5 wrong tries. */
    fun check(pin: String): Boolean {
        if (waitRemainingMs() > 0) return false
        val salt = p.getString("salt", null)?.let { unb64(it) } ?: return false
        val stored = p.getString("hash", null)?.let { unb64(it) } ?: return false
        val ok = MessageDigest.isEqual(stored, hash(pin, salt))
        if (ok) {
            p.edit().putInt("fails", 0).putLong("until", 0).apply()
            locked = false
        } else {
            val fails = p.getInt("fails", 0) + 1
            val e = p.edit().putInt("fails", fails)
            if (fails >= 5) {
                val waitSec = (30L shl (fails - 5).coerceAtMost(7)).coerceAtMost(3600L)
                e.putLong("until", System.currentTimeMillis() + waitSec * 1000)
            }
            e.apply()
        }
        return ok
    }

    val failures: Int get() = p.getInt("fails", 0)

    fun waitRemainingMs(): Long = (p.getLong("until", 0) - System.currentTimeMillis()).coerceAtLeast(0)

    /** Unlocked by fingerprint (verified by Android). */
    fun unlockedByBiometric() {
        p.edit().putInt("fails", 0).putLong("until", 0).apply()
        locked = false
    }

    /** Forget everything (sign-out or "forgot PIN"). */
    fun clear() {
        p.edit().clear().commit()
        hasPin = false
        bioState = false
        locked = true
    }

    fun onBackground() {
        backgroundAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        if (backgroundAt == 0L || !hasPin) return
        val away = (SystemClock.elapsedRealtime() - backgroundAt) / 1000
        if (away >= timeoutSec) locked = true
        backgroundAt = 0L
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 20_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
