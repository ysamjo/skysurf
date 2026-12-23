package com.forkedlab.skysurf

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.time.LocalDate

/** Settings. The API key is typed on the phone and stored encrypted with a key that can't leave the phone. */
class Config(ctx: Context) {
    private val p = ctx.getSharedPreferences("skysurf", Context.MODE_PRIVATE)

    var model: String
        get() = p.getString("model", MODELS[0])!!.takeIf { it in MODELS } ?: MODELS[0]
        set(v) = p.edit().putString("model", v).apply()
    /** The old way, for the comparison: one screenshot, wait for the whole answer, one action, repeat. */
    var oldWay: Boolean
        get() = p.getBoolean("oldWay", false)
        set(v) = p.edit().putBoolean("oldWay", v).apply()
    var showClock: Boolean
        get() = p.getBoolean("clock", true)
        set(v) = p.edit().putBoolean("clock", v).apply()
    var speak: Boolean
        get() = p.getBoolean("speak", true)
        set(v) = p.edit().putBoolean("speak", v).apply()

    /** Free tier: no speculative request, fewer steps, shorter history. */
    var frugal: Boolean
        get() = p.getBoolean("frugal", true)
        set(v) = p.edit().putBoolean("frugal", v).apply()

    /** Read-only: no typing, no Enter and no risky button is confirmed while this is on. */
    var readOnly: Boolean
        get() = p.getBoolean("readOnly", false)
        set(v) = p.edit().putBoolean("readOnly", v).apply()

    val usageToday: Int
        get() = if (p.getString("usageDate", "") == LocalDate.now().toString()) p.getInt("usageCount", 0) else 0

    @Synchronized fun noteRequest() {
        val today = LocalDate.now().toString()
        val count = if (p.getString("usageDate", "") == today) p.getInt("usageCount", 0) else 0
        p.edit().putString("usageDate", today).putInt("usageCount", count + 1).apply()
    }

    /** Keep listening with the screen off, so "unlock the phone" works. */
    var always: Boolean
        get() = p.getBoolean("always", false)
        set(v) = p.edit().putBoolean("always", v).apply()

    /** Speech output: "system" for the Android voice, "tinyf"/"tinym" for the built-in tiny-voca-de voice (default). */
    var voice: String
        get() = p.getString("voice", "tinyf")!!.takeIf { it in VOICES } ?: "tinyf"
        set(v) = p.edit().putString("voice", v).apply()

    /** The dot between the navigation buttons starts and stops listening. Off by default. */
    var dot: Boolean
        get() = p.getBoolean("dot", false)
        set(v) = p.edit().putBoolean("dot", v).apply()

    /** Wait for the wake word "ok pixel" instead of taking every word as a command. */
    var wake: Boolean
        get() = p.getBoolean("wake", true)
        set(v) = p.edit().putBoolean("wake", v).apply()

    val hasKey get() = apiKey.isNotBlank()
    var apiKey: String
        get() = runCatching {
            val raw = Base64.decode(p.getString("key", "")!!, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, raw, 0, 12))
            String(c.doFinal(raw, 12, raw.size - 12))
        }.getOrDefault("")
        set(v) {
            if (v.isBlank()) { p.edit().remove("key").apply(); return }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, secret())
            p.edit().putString("key", Base64.encodeToString(c.iv + c.doFinal(v.trim().toByteArray()), Base64.NO_WRAP)).apply()
        }

    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("skysurf", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("skysurf", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    companion object {
        /** Free-tier friendly models first; Flash has a much smaller daily allowance. */
        val MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.1-flash-lite")
        val VOICES = listOf("system", "tinyf", "tinym")
    }
}
