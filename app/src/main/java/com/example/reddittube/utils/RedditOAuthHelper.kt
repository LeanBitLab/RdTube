package com.lean.reddittube.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object RedditOAuthHelper {
    private const val PREFS_NAME = APP_PREFS

    private const val KEY_ACCESS_TOKEN = "reddit_access_token"
    private const val KEY_TOKEN_EXPIRES_AT = "reddit_token_expires_at"
    private const val KEY_DEVICE_ID = "reddit_device_id"

    // User authentication keys (required for 18+/NSFW content on Reddit API post-2023)
    private const val KEY_USER_ACCESS_TOKEN = "reddit_user_access_token"
    private const val KEY_USER_REFRESH_TOKEN = "reddit_user_refresh_token"
    private const val KEY_USER_TOKEN_EXPIRES_AT = "reddit_user_token_expires_at"
    private const val KEY_USERNAME = "reddit_username"

    // Security keys
    private const val KEY_OAUTH_STATE = "reddit_oauth_state"

    // Custom API Key / Client ID overrides keys
    private const val KEY_ENABLE_OVERRIDES = "pref_reddit_enable_overrides"
    private const val KEY_CUSTOM_CLIENT_ID = "pref_reddit_custom_client_id"
    private const val KEY_CUSTOM_USER_AGENT = "pref_reddit_custom_user_agent"
    private const val KEY_CUSTOM_REDIRECT_URI = "pref_reddit_custom_redirect_uri"

    const val DEFAULT_CLIENT_ID = "yH0aTnJEt6qUgGn835B4vg"
    const val DEFAULT_USER_AGENT = "org.quantumbadger.redreader/1.25.1"
    const val DEFAULT_REDIRECT_URI = "redreader://rr_oauth_redir"
    const val REDIRECT_URI = DEFAULT_REDIRECT_URI

    fun isOverridesEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLE_OVERRIDES, false)
    }

    /** A login belongs to the client ID that made it: Reddit refuses its refresh token under another one. */
    private inline fun changeClient(context: Context, change: () -> Unit) {
        val before = getClientId(context)
        change()
        if (getClientId(context) != before && isLoggedIn(context)) logout(context)
    }

    fun setOverridesEnabled(context: Context, enabled: Boolean) = changeClient(context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_ENABLE_OVERRIDES, enabled)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .apply()
    }

    fun getCustomClientId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_CLIENT_ID, "") ?: ""
    }

    fun setCustomClientId(context: Context, clientId: String) = changeClient(context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CUSTOM_CLIENT_ID, clientId.trim())
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .apply()
    }

    fun getCustomUserAgent(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_USER_AGENT, "") ?: ""
    }

    fun setCustomUserAgent(context: Context, userAgent: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CUSTOM_USER_AGENT, userAgent.trim())
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .apply()
    }

    fun getCustomRedirectUri(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_REDIRECT_URI, "") ?: ""
    }

    /** Only links declared in the manifest come back to the app after the browser login. */
    fun canReceiveRedirect(context: Context, redirectUri: String): Boolean =
        Intent(Intent.ACTION_VIEW, Uri.parse(redirectUri.trim()))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
            .resolveActivity(context.packageManager) != null

    fun setCustomRedirectUri(context: Context, redirectUri: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CUSTOM_REDIRECT_URI, redirectUri.trim())
            .apply()
    }

    fun getClientId(context: Context): String {
        if (isOverridesEnabled(context)) {
            val custom = getCustomClientId(context)
            if (custom.isNotBlank()) return custom
        }
        return DEFAULT_CLIENT_ID
    }

    fun getUserAgent(context: Context): String {
        if (isOverridesEnabled(context)) {
            val custom = getCustomUserAgent(context)
            if (custom.isNotBlank()) return custom
        }
        return DEFAULT_USER_AGENT
    }

    fun getRedirectUri(context: Context): String {
        if (isOverridesEnabled(context)) {
            val custom = getCustomRedirectUri(context)
            if (custom.isNotBlank()) return custom
        }
        return DEFAULT_REDIRECT_URI
    }

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_USER_REFRESH_TOKEN, "").isNullOrEmpty()
    }

    fun getRefreshToken(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_USER_REFRESH_TOKEN, null)?.takeIf { it.isNotEmpty() }
    }

    /** Stores a session received from another device; the access token is refreshed on next use. */
    fun saveSession(context: Context, refreshToken: String, username: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_USER_REFRESH_TOKEN, refreshToken)
            .putString(KEY_USERNAME, username)
            .remove(KEY_USER_ACCESS_TOKEN)
            .remove(KEY_USER_TOKEN_EXPIRES_AT)
            .apply()
    }

    fun getUsername(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_USERNAME, null)?.takeIf { it.isNotBlank() }
    }

    /** Drops only the user's tokens: a login that is under way keeps its OAuth state. */
    private fun endSession(prefs: android.content.SharedPreferences) {
        prefs.edit()
            .remove(KEY_USER_ACCESS_TOKEN)
            .remove(KEY_USER_REFRESH_TOKEN)
            .remove(KEY_USER_TOKEN_EXPIRES_AT)
            .remove(KEY_USERNAME)
            .apply()
    }

    fun logout(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_USER_ACCESS_TOKEN)
            .remove(KEY_USER_REFRESH_TOKEN)
            .remove(KEY_USER_TOKEN_EXPIRES_AT)
            .remove(KEY_USERNAME)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_OAUTH_STATE)
            .apply()
    }

    fun launchLogin(context: Context) {
        val clientId = getClientId(context)
        val redirectUri = getRedirectUri(context)
        val state = UUID.randomUUID().toString()

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_OAUTH_STATE, state).apply()

        val authUrl = "https://www.reddit.com/api/v1/authorize.compact?" +
            "client_id=$clientId" +
            "&response_type=code" +
            "&state=$state" +
            "&redirect_uri=${Uri.encode(redirectUri)}" +
            "&duration=permanent" +
            "&scope=identity,read,mysubreddits,history"

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    suspend fun handleOAuthCallback(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val code = uri.getQueryParameter("code") ?: return@withContext false
        val state = uri.getQueryParameter("state")

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedState = prefs.getString(KEY_OAUTH_STATE, null)
        prefs.edit().remove(KEY_OAUTH_STATE).apply()

        if (savedState == null || state != savedState) {
            Log.e("RedditOAuth", "OAuth state mismatch or missing, possible CSRF attack")
            return@withContext false
        }

        val json = requestToken(
            context,
            "grant_type=authorization_code&code=${Uri.encode(code)}&redirect_uri=${Uri.encode(getRedirectUri(context))}"
        ) ?: return@withContext false
        val accessToken = json.optString("access_token")
        if (accessToken.isEmpty()) return@withContext false

        prefs.edit()
            .putString(KEY_USER_ACCESS_TOKEN, accessToken)
            .putString(KEY_USER_REFRESH_TOKEN, json.optString("refresh_token"))
            .putLong(KEY_USER_TOKEN_EXPIRES_AT, System.currentTimeMillis() + (json.optLong("expires_in", 3600L) * 1000L))
            .apply()
        fetchAndSaveUsername(context, accessToken, prefs)
        true
    }

    /**
     * POST to Reddit's token endpoint (same headers for every grant type); null on any failure.
     * [onRefused] runs when Reddit rejects the grant itself (HTTP 400), not on network or rate limit failures.
     */
    private fun requestToken(context: Context, params: String, onRefused: () -> Unit = {}): JSONObject? {
        val conn = URL("https://www.reddit.com/api/v1/access_token").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            val authBase64 = Base64.encodeToString("${getClientId(context)}:".toByteArray(), Base64.NO_WRAP)
            conn.setRequestProperty("Authorization", "Basic $authBase64")
            conn.setRequestProperty("User-Agent", getUserAgent(context))
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.outputStream.use { it.write(params.toByteArray()) }
            if (conn.responseCode != 200) {
                Log.e("RedditOAuth", "Token request failed with code: ${conn.responseCode}")
                if (conn.responseCode == 400) onRefused()
                return null
            }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            Log.e("RedditOAuth", "Token request error: ${e.message}")
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchAndSaveUsername(context: Context, accessToken: String, prefs: android.content.SharedPreferences) {
        val conn = URL("https://oauth.reddit.com/api/v1/me").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            conn.setRequestProperty("User-Agent", getUserAgent(context))
            conn.connectTimeout = 10000
            conn.readTimeout = 10000

            if (conn.responseCode == 200) {
                val name = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("name")
                if (name.isNotEmpty()) {
                    prefs.edit().putString(KEY_USERNAME, name).apply()
                }
            }
        } catch (e: Exception) {
            Log.w("RedditOAuth", "Failed to fetch username: ${e.message}")
        } finally {
            conn.disconnect()
        }
    }

    @Synchronized
    fun getOrFetchAccessToken(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // 1. If user is logged in, use and refresh User Access Token (unlocks 18+/NSFW content!)
        val userRefreshToken = prefs.getString(KEY_USER_REFRESH_TOKEN, "")
        if (!userRefreshToken.isNullOrEmpty()) {
            val userAccessToken = prefs.getString(KEY_USER_ACCESS_TOKEN, "")
            val userExpiresAt = prefs.getLong(KEY_USER_TOKEN_EXPIRES_AT, 0L)

            if (!userAccessToken.isNullOrEmpty() && System.currentTimeMillis() < userExpiresAt - 120000L) {
                return userAccessToken
            }

            // Refresh user token
            val refreshedToken = refreshUserToken(context, prefs, userRefreshToken)
            if (refreshedToken != null) {
                return refreshedToken
            }
        }

        // 2. Fallback to application-only anonymous token
        val currentToken = prefs.getString(KEY_ACCESS_TOKEN, "")
        val expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)

        if (!currentToken.isNullOrEmpty() && System.currentTimeMillis() < expiresAt - 120000L) {
            return currentToken
        }

        var deviceId = prefs.getString(KEY_DEVICE_ID, "")
        if (deviceId.isNullOrEmpty()) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }

        val json = requestToken(context, "grant_type=https://oauth.reddit.com/grants/installed_client&device_id=$deviceId") ?: return null
        val token = json.optString("access_token")
        if (token.isEmpty()) return null
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, token)
            .putLong(KEY_TOKEN_EXPIRES_AT, System.currentTimeMillis() + (json.optLong("expires_in", 3600L) * 1000L))
            .apply()
        return token
    }

    private fun refreshUserToken(context: Context, prefs: android.content.SharedPreferences, refreshToken: String): String? {
        val json = requestToken(context, "grant_type=refresh_token&refresh_token=${Uri.encode(refreshToken)}", onRefused = {
            // Access was revoked: end the session, unless a new login replaced it meanwhile
            if (prefs.getString(KEY_USER_REFRESH_TOKEN, "") == refreshToken) endSession(prefs)
        }) ?: return null
        val token = json.optString("access_token")
        if (token.isEmpty()) return null
        prefs.edit()
            .putString(KEY_USER_ACCESS_TOKEN, token)
            .putLong(KEY_USER_TOKEN_EXPIRES_AT, System.currentTimeMillis() + (json.optLong("expires_in", 3600L) * 1000L))
            .apply()
        return token
    }
}
