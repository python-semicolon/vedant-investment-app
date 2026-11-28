package com.vedantinvest.app.data

import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.Firebase
import com.vedantinvest.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** An error from the sign-in API, with the server's message */
class LoginException(
    message: String,
    /** The code can no longer be used; the user must start again */
    val expired: Boolean = false,
) : Exception(message)

/** What the server sends back once the password is right and the code has been emailed */
data class CodeChallenge(
    val userId: String,
    val challenge: String,
    val maskedEmail: String,
    val expiresInSeconds: Int,
    val resendAfterSeconds: Int,
)

sealed interface LoginStart {
    /** Office hours (9 AM to 6 PM IST): a code was emailed and must be entered */
    data class CodeSent(val challenge: CodeChallenge) : LoginStart
    /** Outside office hours the password was enough; null if the account is not active */
    data class SignedIn(val user: AppUser?) : LoginStart
}

/**
 * Sign-in goes through the website's API (api/login/start and api/login/verify), which checks
 * the password, sends the office-hours code and returns a Firebase session. The app never
 * sees or stores passwords beyond sending them to that API over HTTPS.
 */
object AuthRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = "application/json".toMediaType()

    private suspend fun postJson(path: String, body: JSONObject, bearer: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(BuildConfig.API_BASE_URL + path)
                .post(body.toString().toRequestBody(json))
                .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
                .build()
            val response = try {
                client.newCall(request).execute()
            } catch (e: IOException) {
                throw LoginException("Network error. Check your connection and try again.")
            }
            response.use {
                val text = it.body?.string().orEmpty()
                val data = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!it.isSuccessful) {
                    throw LoginException(
                        data.optString("error").ifBlank { "Something went wrong. Please try again." },
                        expired = data.optBoolean("expired", false),
                    )
                }
                data
            }
        }

    suspend fun startLogin(userId: String, password: String): LoginStart {
        val result = postJson("/api/login/start", JSONObject().put("userId", userId).put("password", password))
        if (!result.optBoolean("otpRequired", true)) {
            return LoginStart.SignedIn(signInWithToken(result.getString("token")))
        }
        return LoginStart.CodeSent(
            CodeChallenge(
                userId = result.getString("userId"),
                challenge = result.getString("challenge"),
                maskedEmail = result.optString("email"),
                expiresInSeconds = result.optInt("expiresInSeconds", 600),
                resendAfterSeconds = result.optInt("resendAfterSeconds", 60),
            ),
        )
    }

    suspend fun completeLogin(challenge: CodeChallenge, code: String): AppUser? {
        val result = postJson(
            "/api/login/verify",
            JSONObject().put("userId", challenge.userId).put("challenge", challenge.challenge).put("code", code),
        )
        return signInWithToken(result.getString("token"))
    }

    private suspend fun signInWithToken(token: String): AppUser? {
        val credential = Firebase.auth.signInWithCustomToken(token).await()
        val uid = credential.user?.uid ?: return null
        val profile = loadProfile(uid)
        if (profile == null || !profile.isActive) {
            Firebase.auth.signOut()
            return null
        }
        return profile
    }

    /** The signed-in staff member, if a session from an earlier launch is still valid */
    suspend fun restoreSession(): AppUser? {
        val uid = Firebase.auth.currentUser?.uid ?: return null
        val profile = runCatching { loadProfile(uid) }.getOrNull()
        if (profile == null || !profile.isActive) {
            Firebase.auth.signOut()
            return null
        }
        return profile
    }

    private suspend fun loadProfile(uid: String): AppUser? {
        val snapshot = Firebase.firestore.collection("users").whereEqualTo("userId", uid).get().await()
        val data = snapshot.documents.firstOrNull()?.data ?: return null
        return userFrom(data)
    }

    fun userFrom(data: Map<String, Any?>) = AppUser(
        userId = data["userId"].asText(),
        displayName = data["displayName"].asText(),
        email = data["email"].asText(),
        role = data["role"].asText(),
        isActive = data["isActive"].asBool(),
    )

    /** Emails a reset code (and link) if the account exists; the answer is the same either way */
    suspend fun requestPasswordReset(identifier: String) {
        postJson("/api/password/forgot", JSONObject().put("identifier", identifier))
    }

    suspend fun resetPassword(identifier: String, code: String, password: String) {
        postJson(
            "/api/password/reset",
            JSONObject().put("identifier", identifier).put("code", code).put("password", password),
        )
    }

    /** Checks the signed-in user's password again, before a sensitive action */
    suspend fun verifyPassword(password: String): Boolean {
        val user = Firebase.auth.currentUser ?: return false
        return try {
            val idToken = user.getIdToken(false).await().token ?: return false
            postJson("/api/auth/verify-password", JSONObject().put("password", password), bearer = idToken)
                .optBoolean("valid", false)
        } catch (e: Exception) {
            false
        }
    }

    fun signOut() {
        Firebase.auth.signOut()
    }
}
