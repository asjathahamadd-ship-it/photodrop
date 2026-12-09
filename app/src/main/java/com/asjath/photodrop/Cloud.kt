package com.asjath.photodrop

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Talks to Supabase: login (same username/password as the ADCC app) and upload. */
object Cloud {
    const val URL_BASE = "https://lfyivbmwdgovvmbkxnqv.supabase.co"
    const val KEY = "sb_publishable_lQvZkU-cNR2DyqF7uAbBzA_JMpW1KBq"
    const val BUCKET = "photodrop"
    const val EMAIL_DOMAIN = "adcc-qs.app"
    const val WEBSITE = "https://asjathahamadd-ship-it.github.io/photodrop/"

    private fun prefs(c: Context) = c.getSharedPreferences("photodrop", Context.MODE_PRIVATE)

    fun username(c: Context): String = prefs(c).getString("username", "") ?: ""
    fun loggedIn(c: Context) = !prefs(c).getString("refresh", "").isNullOrEmpty()
    fun logout(c: Context) = prefs(c).edit().clear().apply()

    private class Resp(val code: Int, val body: String)

    private fun call(method: String, path: String, token: String?, body: ByteArray?, type: String,
                     extra: Map<String, String> = emptyMap()): Resp {
        val conn = URL(URL_BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 180000
        conn.setRequestProperty("apikey", KEY)
        conn.setRequestProperty("Authorization", "Bearer " + (token ?: KEY))
        conn.setRequestProperty("Content-Type", type)
        extra.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (body != null) {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return Resp(code, text)
    }

    private fun saveSession(c: Context, j: JSONObject, user: String? = null) {
        val e = prefs(c).edit()
            .putString("access", j.getString("access_token"))
            .putString("refresh", j.getString("refresh_token"))
            .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60000)
            .putString("uid", j.getJSONObject("user").getString("id"))
        if (user != null) e.putString("username", user)
        e.apply()
    }

    /** Returns null if OK, otherwise an error message. Background thread only. */
    fun login(c: Context, user: String, password: String): String? = try {
        val u = user.trim().lowercase()
        val email = if (u.contains("@")) u else "$u@$EMAIL_DOMAIN"
        val body = JSONObject().put("email", email).put("password", password).toString().toByteArray()
        val r = call("POST", "/auth/v1/token?grant_type=password", null, body, "application/json")
        if (r.code == 200) { saveSession(c, JSONObject(r.body), u.substringBefore("@")); null }
        else if (r.code == 400) "Wrong username or password"
        else "Login failed (${r.code})"
    } catch (e: Exception) {
        "No internet connection"
    }

    private fun token(c: Context): Pair<String, String>? {
        val p = prefs(c)
        if (System.currentTimeMillis() < p.getLong("expires", 0)) {
            return Pair(p.getString("access", "")!!, p.getString("uid", "")!!)
        }
        val body = JSONObject().put("refresh_token", p.getString("refresh", "")).toString().toByteArray()
        val r = call("POST", "/auth/v1/token?grant_type=refresh_token", null, body, "application/json")
        if (r.code != 200) return null
        saveSession(c, JSONObject(r.body))
        return Pair(p.getString("access", "")!!, p.getString("uid", "")!!)
    }

    private fun fileName(c: Context, uri: Uri): String {
        try {
            c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0)
            }
        } catch (_: Exception) { }
        return "photo_${System.currentTimeMillis()}.jpg"
    }

    private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(100)

    /** Uploads one photo/video in full quality to <user>/<date>/<name>. Background thread only. */
    fun upload(c: Context, uri: Uri, date: String): Boolean {
        return try {
            val (tok, uid) = token(c) ?: return false
            val type = c.contentResolver.getType(uri) ?: "application/octet-stream"
            val bytes = c.contentResolver.openInputStream(uri)?.use { input ->
                ByteArrayOutputStream().also { input.copyTo(it, 256 * 1024) }.toByteArray()
            } ?: return false
            val name = safe(fileName(c, uri))
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            for (n in 0..20) {
                val tryName = if (n == 0) name else "${base}_$n$ext"
                val path = "/storage/v1/object/$BUCKET/$uid/$date/" + URLEncoder.encode(tryName, "UTF-8").replace("+", "%20")
                val r = call("POST", path, tok, bytes, type, mapOf("x-upsert" to "false"))
                if (r.code in 200..299) return true
                // same file name already on that date -> try name_1, name_2 ...
                if (!(r.code == 409 || r.body.contains("exists", true) || r.body.contains("Duplicate", true))) return false
            }
            false
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }
}
