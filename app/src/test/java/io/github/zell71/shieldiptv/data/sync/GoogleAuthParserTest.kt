package io.github.zell71.shieldiptv.data.sync

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleAuthParserTest {
    private val now = 1_000_000L

    @Test fun readsDeviceCode() {
        val code = GoogleAuthParser.deviceCode(
            """{"device_code":"dc-1","user_code":"GQVQ-JKEC","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}""",
            now,
        )
        assertEquals("GQVQ-JKEC", code.userCode)
        assertEquals("https://www.google.com/device", code.verificationUrl)
        assertEquals(now + 1_800_000L, code.expiresAt)
        assertEquals(5, code.intervalSeconds)
        assertTrue("device code must not show in logs", !code.toString().contains("dc-1"))
    }

    @Test(expected = GoogleAuthException::class)
    fun deviceCodeErrorIsReported() {
        GoogleAuthParser.deviceCode("""{"error":"invalid_client","error_description":"The OAuth client was not found."}""", now)
    }

    @Test fun pollStates() {
        assertEquals(TokenPoll.Pending, GoogleAuthParser.poll("""{"error":"authorization_pending"}""", now))
        assertEquals(TokenPoll.SlowDown, GoogleAuthParser.poll("""{"error":"slow_down"}""", now))
        assertEquals(TokenPoll.Denied, GoogleAuthParser.poll("""{"error":"access_denied"}""", now))
        assertEquals(TokenPoll.Expired, GoogleAuthParser.poll("""{"error":"expired_token"}""", now))
        assertTrue(GoogleAuthParser.poll("not json", now) is TokenPoll.Failed)
    }

    @Test fun grantedTokensKeepScopesAndHideValues() {
        val poll = GoogleAuthParser.poll(
            """{"access_token":"at-secret","expires_in":3599,"refresh_token":"rt-secret","id_token":"x.y.z",
               "scope":"openid https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/drive.appdata","token_type":"Bearer"}""",
            now,
        ) as TokenPoll.Granted
        val t = poll.tokens
        assertEquals("rt-secret", t.refreshToken)
        assertTrue(GoogleScopes.DRIVE_APPDATA in t.scopes)
        assertEquals(now + (3599 - 60) * 1000L, t.expiresAt)
        assertTrue(!t.toString().contains("secret"))
    }

    @Test fun refreshKeepsOldRefreshToken() {
        val t = GoogleAuthParser.refreshed("""{"access_token":"new","expires_in":3600}""", now, "old-refresh")
        assertEquals("new", t.accessToken)
        assertEquals("old-refresh", t.refreshToken)
        assertNull(t.idToken)
    }

    @Test(expected = SignedOutException::class)
    fun revokedRefreshMeansSignedOut() {
        GoogleAuthParser.refreshed("""{"error":"invalid_grant","error_description":"Token has been expired or revoked."}""", now, "old")
    }

    @Test fun readsAccountFromIdToken() {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"iss":"https://accounts.google.com","sub":"1234567890","email":"someone@example.com","email_verified":true}""".toByteArray())
        val account = GoogleAuthParser.account("header.$payload.signature")
        assertEquals("1234567890", account.subject)
        assertEquals("someone@example.com", account.email)
    }

    @Test fun asksForOnlyThreeScopes() {
        assertEquals(listOf("openid", "email", "https://www.googleapis.com/auth/drive.appdata"), GoogleScopes.all)
    }
}
