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

/** Settings. The Google tokens are typed in by signing in and stored encrypted with a key that can't leave the phone. */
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

    /** Keep listening with the screen off, so "unlock the phone" works. */
    var always: Boolean
        get() = p.getBoolean("always", false)
        set(v) = p.edit().putBoolean("always", v).apply()

    val signedIn get() = read("refresh").isNotBlank()
    var email: String
        get() = read("email")
        set(v) = write("email", v)
    var refreshToken: String
        get() = read("refresh")
        set(v) = write("refresh", v)
    var accessToken: String
        get() = read("access")
        set(v) = write("access", v)
    /** Unix time in milliseconds at which the short-lived access token expires. */
    var expiresAt: Long
        get() = p.getLong("expiresAt", 0)
        set(v) = p.edit().putLong("expiresAt", v).apply()
    var projectId: String
        get() = read("project")
        set(v) = write("project", v)

    fun signOut() {
        p.edit().remove("email").remove("refresh").remove("access").remove("expiresAt").remove("project").apply()
    }

    private fun read(name: String): String = runCatching {
        val raw = Base64.decode(p.getString(name, "")!!, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12))
    }.getOrDefault("")

    private fun write(name: String, value: String) {
        if (value.isBlank()) { p.edit().remove(name).apply(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, secret())
        p.edit().putString(name, Base64.encodeToString(c.iv + c.doFinal(value.trim().toByteArray()), Base64.NO_WRAP)).apply()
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
        /** Cloud Code Assist model ids available with a personal Google AI Pro/Ultra plan. */
        val MODELS = listOf("gemini-3-flash-agent", "gemini-3.5-flash-low", "gemini-3.1-pro-low")
    }
}
