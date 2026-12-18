package com.friday.tutor.cloud

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * One login for Friday and Metal Guardian: the same Firebase project ("metal-guardian"),
 * email + password. Uses the public REST APIs (no Google Play services needed).
 * Security comes from the Firestore rules: each user can only read/write users/{his uid}/...
 * The password is never stored – only the login tokens, in the app's private storage.
 */
object Firebase {
    // Same web config Metal Guardian uses (public by design)
    const val API_KEY = "AIzaSyC1-EUWJTLnsL3xARoRquNDclIg62xr0hg"
    const val PROJECT = "metal-guardian"
    private const val REFERER = "https://syedrahatalizaidi09-maker.github.io/metal-guardian/"
    private const val DOCS = "projects/$PROJECT/databases/(default)/documents"
    private const val FS = "https://firestore.googleapis.com/v1/"

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    class CloudError(msg: String) : Exception(msg)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("friday_cloud", Context.MODE_PRIVATE)

    fun email(ctx: Context): String = sp(ctx).getString("email", "") ?: ""
    fun uid(ctx: Context): String = sp(ctx).getString("uid", "") ?: ""
    fun loggedIn(ctx: Context) = uid(ctx).isNotBlank() && (sp(ctx).getString("refresh", "") ?: "").isNotBlank()

    private fun call(req: Request): JSONObject {
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val j = try { if (body.isBlank()) JSONObject() else JSONObject(body) } catch (e: Exception) { JSONObject() }
            if (!r.isSuccessful) {
                val msg = j.optJSONObject("error")?.optString("message").orEmpty()
                    .ifBlank { j.optString("error_description") }.ifBlank { "HTTP ${r.code}" }
                throw CloudError(friendly(msg, r.code))
            }
            return j
        }
    }

    private fun friendly(m: String, code: Int): String = when {
        m.contains("INVALID_LOGIN_CREDENTIALS") || m.contains("INVALID_PASSWORD") -> "Email ya password ghalat hai"
        m.contains("EMAIL_NOT_FOUND") -> "Ye email registered nahi"
        m.contains("EMAIL_EXISTS") -> "Is email se account pehle se bana hai — Login karein"
        m.contains("WEAK_PASSWORD") -> "Password kam az kam 6 characters"
        m.contains("INVALID_EMAIL") -> "Email sahi likhein"
        m.contains("TOO_MANY_ATTEMPTS") -> "Bohat koshishen — thori der baad try karein"
        m.contains("OPERATION_NOT_ALLOWED") || m.contains("ADMIN_ONLY") -> "Naya account band hai — Metal Guardian wale account se login karein"
        m.contains("TOKEN_EXPIRED") || m.contains("INVALID_REFRESH_TOKEN") || m.contains("USER_NOT_FOUND") -> "Login expire ho gaya — dobara login karein"
        code == 403 || m.contains("PERMISSION_DENIED") -> "Cloud ne ijazat nahi di ($m)"
        else -> m
    }

    private fun post(url: String, body: JSONObject) = Request.Builder().url(url)
        .header("Referer", REFERER).post(body.toString().toRequestBody(JSON)).build()

    private fun saveAuth(ctx: Context, email: String, uid: String, id: String, refresh: String, expiresIn: Long) {
        sp(ctx).edit().putString("email", email).putString("uid", uid).putString("id", id)
            .putString("refresh", refresh).putLong("exp", System.currentTimeMillis() + (expiresIn - 120) * 1000).apply()
    }

    fun signIn(ctx: Context, email: String, password: String, create: Boolean = false) {
        val ep = if (create) "signUp" else "signInWithPassword"
        val j = call(post("https://identitytoolkit.googleapis.com/v1/accounts:$ep?key=$API_KEY",
            JSONObject().put("email", email.trim()).put("password", password).put("returnSecureToken", true)))
        saveAuth(ctx, j.optString("email", email.trim()), j.getString("localId"), j.getString("idToken"),
            j.getString("refreshToken"), j.optString("expiresIn", "3600").toLongOrNull() ?: 3600)
    }

    fun resetPassword(email: String) {
        call(post("https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=$API_KEY",
            JSONObject().put("requestType", "PASSWORD_RESET").put("email", email.trim())))
    }

    fun signOut(ctx: Context) { sp(ctx).edit().clear().apply() }

    /** A valid ID token (refreshed when needed). */
    @Synchronized
    fun token(ctx: Context): String {
        val s = sp(ctx)
        val id = s.getString("id", "") ?: ""
        if (id.isNotBlank() && System.currentTimeMillis() < s.getLong("exp", 0)) return id
        val refresh = s.getString("refresh", "") ?: throw CloudError("Login nahi hai")
        if (refresh.isBlank()) throw CloudError("Login nahi hai")
        val req = Request.Builder().url("https://securetoken.googleapis.com/v1/token?key=$API_KEY")
            .header("Referer", REFERER)
            .post("grant_type=refresh_token&refresh_token=$refresh".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        val j = try { call(req) } catch (e: CloudError) {
            if (e.message?.contains("expire") == true) signOut(ctx); throw e
        }
        saveAuth(ctx, email(ctx), j.optString("user_id", uid(ctx)), j.getString("id_token"),
            j.optString("refresh_token", refresh), j.optString("expires_in", "3600").toLongOrNull() ?: 3600)
        return j.getString("id_token")
    }

    // ---------------- Firestore (REST) ----------------

    data class Doc(val id: String, val v: String?, val at: Long)

    private fun parseDoc(o: JSONObject): Doc {
        val f = o.optJSONObject("fields") ?: JSONObject()
        val v = f.optJSONObject("v")?.optString("stringValue")
        val atF = f.optJSONObject("at")
        val at = atF?.optString("integerValue")?.toLongOrNull() ?: atF?.optDouble("doubleValue")?.toLong() ?: 0L
        return Doc(o.optString("name").substringAfterLast('/'), v, at)
    }

    private fun get(ctx: Context, url: String): JSONObject? {
        val req = Request.Builder().url(url).header("Referer", REFERER)
            .header("Authorization", "Bearer ${token(ctx)}").get().build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val m = try { JSONObject(body).optJSONObject("error")?.optString("message").orEmpty() } catch (_: Exception) { "" }
                throw CloudError(friendly(m.ifBlank { "HTTP ${r.code}" }, r.code))
            }
            return JSONObject(body)
        }
    }

    /** All documents of users/{uid}/{collection}. */
    fun list(ctx: Context, collection: String): List<Doc> {
        val out = mutableListOf<Doc>()
        var page = ""
        do {
            val j = get(ctx, "$FS$DOCS/users/${uid(ctx)}/$collection?pageSize=300" +
                if (page.isNotBlank()) "&pageToken=$page" else "") ?: break
            val a = j.optJSONArray("documents") ?: JSONArray()
            for (i in 0 until a.length()) out += parseDoc(a.getJSONObject(i))
            page = j.optString("nextPageToken")
        } while (page.isNotBlank())
        return out
    }

    /** One document of users/{uid}/{collection}/{id}, or null. */
    fun getDoc(ctx: Context, collection: String, id: String): Doc? =
        get(ctx, "$FS$DOCS/users/${uid(ctx)}/$collection/$id")?.let { parseDoc(it) }

    /** Writes (v != null) and deletes (v == null) in batches. */
    fun commit(ctx: Context, collection: String, changes: List<Pair<String, String?>>, device: String) {
        if (changes.isEmpty()) return
        val base = "$DOCS/users/${uid(ctx)}/$collection/"
        var batch = JSONArray(); var size = 0
        fun send() {
            if (batch.length() == 0) return
            call(Request.Builder().url("$FS$DOCS:commit").header("Referer", REFERER)
                .header("Authorization", "Bearer ${token(ctx)}")
                .post(JSONObject().put("writes", batch).toString().toRequestBody(JSON)).build())
            batch = JSONArray(); size = 0
        }
        for ((id, v) in changes) {
            if (v == null) batch.put(JSONObject().put("delete", base + id))
            else batch.put(JSONObject().put("update", JSONObject().put("name", base + id).put("fields", JSONObject()
                .put("v", JSONObject().put("stringValue", v))
                .put("at", JSONObject().put("integerValue", System.currentTimeMillis().toString()))
                .put("dev", JSONObject().put("stringValue", device)))))
            size += (v?.length ?: 0) + 200
            if (batch.length() >= 100 || size > 3_000_000) send()
        }
        send()
    }
}
