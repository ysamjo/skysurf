package com.forkedlab.skysurf

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Signs in with the Google account that already has the AI Pro/Ultra subscription. */
class SignInActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var retry: Button
    private var server: ServerSocket? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B0F14.toInt()); setPadding(60, 40, 60, 40)
        }
        status = TextView(this).apply {
            text = "Opening Google…"; textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }
        retry = Button(this).apply { text = "Try again"; visibility = android.view.View.GONE }
        page.addView(status); page.addView(retry)
        setContentView(page)

        retry.setOnClickListener { recreate() }
        val verifier = random()
        val state = random()
        val ready = CountDownLatch(1)
        Thread {
            runCatching {
                server = ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1")).also {
                    it.soTimeout = 300_000
                    ready.countDown()
                    val code = waitForCode(it, state)
                    ui { status.text = "Finishing sign-in…" }
                    GoogleAuth(Config(this@SignInActivity)).completeSignIn(code, verifier)
                    ui { setResult(RESULT_OK); finish() }
                }
            }.onFailure { e ->
                ready.countDown()
                ui {
                    status.text = e.message ?: "Sign-in failed"
                    retry.visibility = android.view.View.VISIBLE
                }
            }
        }.start()
        ready.await(5, TimeUnit.SECONDS)
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GoogleAuth(Config(this)).authUrl(challenge(verifier), state))))
    }

    override fun onDestroy() {
        runCatching { server?.close() }
        super.onDestroy()
    }

    private fun waitForCode(s: ServerSocket, state: String): String {
        val client = s.accept()
        val out = client.getOutputStream()
        try {
            val input = client.getInputStream().bufferedReader()
            val path = input.readLine()?.split(' ')?.getOrNull(1).orEmpty()
            while (input.readLine()?.isNotEmpty() == true) Unit
            val q = path.substringAfter('?', "")
            val p = q.split('&').mapNotNull { part ->
                val kv = part.split('=', limit = 2)
                if (kv.size == 2) URLDecoder.decode(kv[0], "UTF-8") to URLDecoder.decode(kv[1], "UTF-8") else null
            }.toMap()
            val page = if (p["error"] != null || p["state"] != state) {
                "Sign-in failed. Return to Skysurf and try again."
            } else "Signed in. You can return to Skysurf."
            val html = "<!doctype html><meta name=\"viewport\" content=\"width=device-width\">" +
                "<body style=\"font:18px system-ui;background:#0b0f14;color:white;padding:2rem\">$page</body>"
            val bytes = html.toByteArray()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            out.write(bytes); out.flush()
            if (p["error"] != null) throw AuthError(p["error_description"] ?: p["error"] ?: "Google sign-in failed")
            if (p["state"] != state) throw AuthError("Sign-in state did not match. Try again.")
            return p["code"] ?: throw AuthError("Google did not send a code.")
        } finally { runCatching { out.close() }; runCatching { client.close() } }
    }

    private fun ui(go: () -> Unit) = runOnUiThread(go)

    private fun random(): String {
        val b = ByteArray(32); SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun challenge(verifier: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
        return Base64.encodeToString(d, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private companion object { const val PORT = 51121 }
}
