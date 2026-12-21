package com.forkedlab.skysurf

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class AuthError(message: String) : Exception(message)

/**
 * OAuth for a personal Google AI Pro/Ultra subscription. The public client id is the one used by
 * Antigravity; the token stays on the phone and is refreshed here instead of in a browser.
 */
class GoogleAuth(private val config: Config) {
    class Tokens(val access: String, val refresh: String, val expiresIn: Long)

    fun authUrl(challenge: String, state: String): String = listOf(
        "client_id" to CLIENT_ID,
        "redirect_uri" to REDIRECT_URI,
        "response_type" to "code",
        "scope" to SCOPES.joinToString(" "),
        "code_challenge" to challenge,
        "code_challenge_method" to "S256",
        "state" to state,
        "access_type" to "offline",
        "prompt" to "consent",
    ).joinToString("&", "$AUTH_URL?") { (k, v) -> "${enc(k)}=${enc(v)}" }

    /** Called after the browser sends the code back to the local server. */
    fun completeSignIn(code: String, verifier: String) {
        val t = exchange(code, verifier)
        if (t.refresh.isEmpty()) throw AuthError("Google did not return a refresh token.")
        config.refreshToken = t.refresh
        config.accessToken = t.access
        config.expiresAt = System.currentTimeMillis() + t.expiresIn * 1000
        runCatching { email(token()).takeIf { it.isNotBlank() }?.let { config.email = it } }
        config.projectId = loadProject(token())
    }

    /** Short-lived access token, refreshed a minute before it runs out. */
    @Synchronized fun token(force: Boolean = false): String {
        val now = System.currentTimeMillis()
        if (!force && config.accessToken.isNotBlank() && config.expiresAt > now + 60_000) return config.accessToken
        val refresh = config.refreshToken
        if (refresh.isBlank()) throw AuthError("Sign in with your Google account first.")
        val t = refresh(refresh)
        config.accessToken = t.access
        config.expiresAt = now + t.expiresIn * 1000
        t.refresh?.let { if (it.isNotBlank()) config.refreshToken = it }
        return t.access
    }

    private fun exchange(code: String, verifier: String): Tokens = tokens(postForm(TOKEN_URL, mapOf(
        "code" to code,
        "client_id" to CLIENT_ID,
        "client_secret" to CLIENT_SECRET,
        "redirect_uri" to REDIRECT_URI,
        "grant_type" to "authorization_code",
        "code_verifier" to verifier,
    )))

    private fun refresh(refresh: String): Tokens = tokens(postForm(TOKEN_URL, mapOf(
        "client_id" to CLIENT_ID,
        "client_secret" to CLIENT_SECRET,
        "refresh_token" to refresh,
        "grant_type" to "refresh_token",
    )))

    private fun tokens(j: JSONObject): Tokens {
        j.optJSONObject("error")?.let { throw AuthError(it.optString("message", "Google sign-in failed").take(200)) }
        val access = j.optString("access_token")
        if (access.isBlank()) throw AuthError("Google sign-in failed: no access token.")
        return Tokens(access, j.optString("refresh_token"), j.optLong("expires_in", 3600))
    }

    private fun email(token: String): String = runCatching {
        val c = URL("$USERINFO?alt=json").openConnection() as HttpURLConnection
        c.requestMethod = "GET"; c.connectTimeout = 5000; c.readTimeout = 5000
        c.setRequestProperty("Authorization", "Bearer $token")
        JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("email")
    }.getOrDefault("")

    /** Project id to put in the request envelope. Discovered once, then kept on the phone. */
    fun project(): String {
        val t = token()
        return loadProject(t).also { config.projectId = it }
    }

    /** Code Assist needs a project id in every request. For personal plans it comes from the account. */
    private fun loadProject(token: String): String {
        config.projectId.takeIf { it.isNotBlank() }?.let { return it }
        val errors = ArrayList<String>()
        for (base in ENDPOINTS) {
            val meta = metadata()
            runCatching {
                val res = postJson("$base/$VERSION:loadCodeAssist", token, JSONObject().put("metadata", meta))
                projectFrom(res)?.let { return it }
                // A few accounts have a tier but no project yet, so provision one.
                res.optJSONArray("allowedTiers")?.let { tiers ->
                    for (i in 0 until tiers.length()) {
                        val tier = tiers.getJSONObject(i)
                        val id = tier.optString("id").takeIf { it.isNotBlank() } ?: continue
                        if (!tier.optBoolean("isDefault") && tiers.length() > 1) continue
                        var op = postJson("$base/$VERSION:onboardUser", token, JSONObject()
                            .put("tierId", id).put("cloudaicompanionProject", JSONObject.NULL).put("metadata", meta))
                        var name = op.optString("name")
                        var waited = 0
                        while (!op.optBoolean("done") && name.isNotBlank() && waited < 60) {
                            Thread.sleep(2000); waited += 2
                            val u = if (name.startsWith("http")) name else "$base/$VERSION/$name"
                            op = getJson(u, token)
                        }
                        projectFrom(op)?.let { return it }
                    }
                }
                errors += "no project at $base"
            }.onFailure { errors += "${it.javaClass.simpleName} at $base" }
        }
        throw AuthError("Could not find a Gemini project (${errors.joinToString()}). Sign in again.")
    }

    private fun projectFrom(j: JSONObject): String? {
        listOf(j, j.optJSONObject("response")).forEach { o ->
            o ?: return@forEach
            o.opt("cloudaicompanionProject")?.let { p ->
                if (p is String && p.isNotBlank()) return p
                if (p is JSONObject) p.optString("id").takeIf { it.isNotBlank() }?.let { return it }
            }
            o.optString("cloudaicompanion_project").takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun postJson(url: String, token: String, body: JSONObject): JSONObject {
        val c = connect(url, "POST", token)
        val bytes = body.toString().toByteArray()
        c.setFixedLengthStreamingMode(bytes.size)
        c.outputStream.use { it.write(bytes) }
        return json(c)
    }

    private fun getJson(url: String, token: String): JSONObject = json(connect(url, "GET", token))

    private fun connect(url: String, method: String, token: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 8000; readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Client-Metadata", CLIENT_META)
            if (method == "POST") doOutput = true
        }

    private fun json(c: HttpURLConnection): JSONObject {
        val text = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (c.responseCode >= 400) throw AuthError(error(text, c.responseCode))
        return runCatching { JSONObject(text) }.getOrElse { throw AuthError("Unexpected Google answer: ${text.take(120)}") }
    }

    private fun postForm(url: String, fields: Map<String, String>): JSONObject {
        val bytes = fields.map { (k, v) -> "${enc(k)}=${enc(v)}" }.joinToString("&").toByteArray()
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 20_000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.setFixedLengthStreamingMode(bytes.size)
        c.outputStream.use { it.write(bytes) }
        val text = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (c.responseCode >= 400) throw AuthError(error(text, c.responseCode))
        return runCatching { JSONObject(text) }.getOrElse { throw AuthError("Unexpected Google answer: ${text.take(120)}") }
    }

    private fun error(text: String, code: Int): String = runCatching {
        val j = JSONObject(text)
        j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }?.take(200) ?: "Google error $code"
    }.getOrDefault("Google error $code")

    // The Antigravity backend only knows desktop platform names in this field.
    private fun metadata() = JSONObject()
        .put("ideType", "ANTIGRAVITY").put("platform", "MACOS").put("pluginType", "GEMINI")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        // Public credentials embedded in the Antigravity clients. They are not personal secrets.
        const val CLIENT_ID = "1071006060591-tmhssin2h21lcre235vtolojh4g403ep.apps.googleusercontent.com"
        const val CLIENT_SECRET = "GOCSPX-" + "K58FWR486LdL" + "J1mLB8sXC4z6qDAf"
        const val REDIRECT_URI = "http://localhost:51121/oauth-callback"
        const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        const val USERINFO = "https://www.googleapis.com/oauth2/v2/userinfo"
        val SCOPES = listOf(
            "https://www.googleapis.com/auth/cloud-platform",
            "https://www.googleapis.com/auth/userinfo.email",
            "https://www.googleapis.com/auth/userinfo.profile",
            "https://www.googleapis.com/auth/cclog",
            "https://www.googleapis.com/auth/experimentsandconfigs",
        )
        /** daily first: that is where a personal subscription's quota lives. */
        val ENDPOINTS = listOf("https://daily-cloudcode-pa.googleapis.com", "https://cloudcode-pa.googleapis.com")
        const val VERSION = "v1internal"
        const val USER_AGENT = "antigravity/2.0.4 darwin/arm64"
        const val CLIENT_META = "{\"ideType\":\"ANTIGRAVITY\",\"platform\":\"MACOS\",\"pluginType\":\"GEMINI\"}"
    }
}
