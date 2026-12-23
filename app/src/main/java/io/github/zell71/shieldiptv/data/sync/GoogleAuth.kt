package io.github.zell71.shieldiptv.data.sync

import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Google's sign-in for TVs (the OAuth 2.0 device flow). The TV shows a short code; you approve it at
 * google.com/device on your phone, and the TV gets its own tokens. No password is ever typed on the TV.
 *
 * The app asks for three things only: who you are (openid, email) and its own hidden folder in your
 * Google Drive (drive.appdata). It can't see any other Drive file. These are non-sensitive scopes,
 * so the Google Cloud project needs no review.
 */
object GoogleScopes {
    const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    val all = listOf("openid", "email", DRIVE_APPDATA)
}

/** What the TV shows while it waits: the code, and the page to type it on. */
data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresAt: Long,
    val intervalSeconds: Int,
) {
    override fun toString() = "DeviceCode(userCode=$userCode, url=$verificationUrl)"
}

/** Tokens are secrets: never logged, never shown, stored encrypted with the Android Keystore. */
data class GoogleTokens(
    val accessToken: String,
    val refreshToken: String?,
    val idToken: String?,
    val expiresAt: Long,
    val scopes: Set<String>,
) {
    override fun toString() = "GoogleTokens(***)"
}

sealed interface TokenPoll {
    data object Pending : TokenPoll
    data object SlowDown : TokenPoll
    data object Denied : TokenPoll
    data object Expired : TokenPoll
    data class Granted(val tokens: GoogleTokens) : TokenPoll
    data class Failed(val message: String) : TokenPoll
}

/** The signed-in person, read from the ID token that came straight from Google over HTTPS. */
data class GoogleAccount(val subject: String, val email: String)

class GoogleAuthException(message: String) : IOException(message)

/** Parsing of Google's replies, kept apart from the network so it can be tested. */
object GoogleAuthParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun deviceCode(body: String, now: Long): DeviceCode {
        val o = obj(body)
        o.str("error")?.let { throw GoogleAuthException(errorText(it, o.str("error_description"))) }
        return DeviceCode(
            deviceCode = o.str("device_code") ?: throw GoogleAuthException("Google's reply had no device code"),
            userCode = o.str("user_code") ?: throw GoogleAuthException("Google's reply had no code to show"),
            verificationUrl = o.str("verification_url") ?: o.str("verification_uri") ?: "https://www.google.com/device",
            expiresAt = now + (o.long("expires_in") ?: 1800L) * 1000L,
            intervalSeconds = (o["interval"]?.jsonPrimitive?.intOrNull ?: 5).coerceAtLeast(1),
        )
    }

    /** Google answers a poll with an error until you approve; HTTP 428 or 400 with these codes. */
    fun poll(body: String, now: Long): TokenPoll {
        val o = runCatching { obj(body) }.getOrElse { return TokenPoll.Failed("Google's reply couldn't be read") }
        return when (o.str("error")) {
            null -> runCatching { TokenPoll.Granted(tokens(o, now, null)) }
                .getOrElse { TokenPoll.Failed(it.message ?: "Google's reply couldn't be read") }
            "authorization_pending" -> TokenPoll.Pending
            "slow_down" -> TokenPoll.SlowDown
            "access_denied" -> TokenPoll.Denied
            "expired_token" -> TokenPoll.Expired
            else -> TokenPoll.Failed(errorText(o.str("error")!!, o.str("error_description")))
        }
    }

    /** A refresh reply has no new refresh token, so the old one is carried over. */
    fun refreshed(body: String, now: Long, refreshToken: String): GoogleTokens {
        val o = obj(body)
        o.str("error")?.let {
            if (it == "invalid_grant") throw SignedOutException()
            throw GoogleAuthException(errorText(it, o.str("error_description")))
        }
        return tokens(o, now, refreshToken)
    }

    /** Reads the subject and email from an ID token's middle part. */
    fun account(idToken: String): GoogleAccount {
        val parts = idToken.split('.')
        if (parts.size < 2) throw GoogleAuthException("Google's sign-in reply was incomplete")
        val payload = String(Base64.getUrlDecoder().decode(parts[1].padEnd((parts[1].length + 3) / 4 * 4, '=')))
        val o = obj(payload)
        val sub = o.str("sub") ?: throw GoogleAuthException("Google's sign-in reply had no account id")
        val email = o.str("email") ?: throw GoogleAuthException("Google's sign-in reply had no email address")
        return GoogleAccount(sub, email)
    }

    private fun tokens(o: JsonObject, now: Long, fallbackRefresh: String?) = GoogleTokens(
        accessToken = o.str("access_token") ?: throw GoogleAuthException("Google's reply had no access token"),
        refreshToken = o.str("refresh_token") ?: fallbackRefresh,
        idToken = o.str("id_token"),
        // A minute early, so a token never runs out halfway through a request.
        expiresAt = now + ((o.long("expires_in") ?: 3600L) - 60L).coerceAtLeast(30L) * 1000L,
        scopes = o.str("scope")?.split(' ')?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
    )

    private fun errorText(code: String, description: String?): String = when (code) {
        "invalid_client" -> "Google didn't recognise this app's sign-in client. Check the client details in the build."
        "unauthorized_client" -> "This sign-in client isn't the TV and limited input type."
        "invalid_scope" -> "Google refused the access this app asks for."
        "access_denied" -> "Sign-in was declined on the phone."
        else -> "Google sign-in failed ($code)" + (description?.takeIf { it.length < 120 }?.let { ": $it" } ?: "")
    }

    private fun obj(body: String): JsonObject = json.parseToJsonElement(body).jsonObject
    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.long(key: String) = this[key]?.jsonPrimitive?.longOrNull
}

/** Google said the sign-in no longer works (revoked, or the password changed). Sign in again. */
class SignedOutException : IOException("Your Google sign-in has ended. Sign in again.")

/** Talks to Google's sign-in endpoints. Nothing here logs a token or a code. */
class GoogleAuthClient(
    private val http: OkHttpClient,
    private val clientId: String,
    private val clientSecret: String,
) {
    val isConfigured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    suspend fun requestCode(): DeviceCode = post(
        DEVICE_URL,
        FormBody.Builder().add("client_id", clientId).add("scope", GoogleScopes.all.joinToString(" ")).build(),
    ) { code, body ->
        if (code !in 200..299 && !body.contains("\"error\"")) throw GoogleAuthException("Google sign-in isn't answering (HTTP $code)")
        GoogleAuthParser.deviceCode(body, System.currentTimeMillis())
    }

    suspend fun poll(device: DeviceCode): TokenPoll = post(
        TOKEN_URL,
        FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("device_code", device.deviceCode)
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .build(),
    ) { _, body -> GoogleAuthParser.poll(body, System.currentTimeMillis()) }

    suspend fun refresh(refreshToken: String): GoogleTokens = post(
        TOKEN_URL,
        FormBody.Builder()
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("refresh_token", refreshToken)
            .add("grant_type", "refresh_token")
            .build(),
    ) { _, body -> GoogleAuthParser.refreshed(body, System.currentTimeMillis(), refreshToken) }

    /** Ends this TV's access on Google's side. Failing is fine: the tokens are deleted here anyway. */
    suspend fun revoke(token: String) {
        runCatching {
            post(REVOKE_URL, FormBody.Builder().add("token", token).build()) { _, _ -> Unit }
        }
    }

    private suspend fun <T> post(url: String, form: FormBody, read: (Int, String) -> T): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).post(form).build()
        http.newCall(request).execute().use { response ->
            read(response.code, response.body?.string().orEmpty())
        }
    }

    private companion object {
        const val DEVICE_URL = "https://oauth2.googleapis.com/device/code"
        const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"
    }
}
