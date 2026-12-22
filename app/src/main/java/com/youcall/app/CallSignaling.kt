package com.youcall.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class YouCallSession(
    val id: String,
    val callerId: String,
    val calleeId: String,
    val callType: String,
    val status: String
)

private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

suspend fun createYouCall(callee: YouUser, me: YouUser, type: String, token: String): YouCallSession = withContext(Dispatchers.IO) {
    val payload = JSONObject()
        .put("caller_id", me.id)
        .put("callee_id", callee.id)
        .put("call_type", type)
        .put("status", "ringing")
    val req = Request.Builder()
        .url("$SUPABASE_URL/rest/v1/call_sessions?select=id,caller_id,callee_id,call_type,status")
        .addHeader("apikey", SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .addHeader("Prefer", "return=representation")
        .post(payload.toString().toRequestBody(jsonType))
        .build()
    http.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Call request failed: $raw")
        val row = JSONArray(raw).getJSONObject(0)
        YouCallSession(row.getString("id"), row.getString("caller_id"), row.getString("callee_id"), row.getString("call_type"), row.getString("status"))
    }
}

suspend fun updateYouCall(id: String, status: String, token: String) = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url("$SUPABASE_URL/rest/v1/call_sessions?id=eq.${enc(id)}")
        .addHeader("apikey", SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .patch(JSONObject().put("status", status).toString().toRequestBody(jsonType))
        .build()
    http.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not update call: $raw")
    }
}

suspend fun fetchYouCalls(userId: String, token: String): List<YouCallSession> = withContext(Dispatchers.IO) {
    val url = "$SUPABASE_URL/rest/v1/call_sessions?select=id,caller_id,callee_id,call_type,status&or=(caller_id.eq.${enc(userId)},callee_id.eq.${enc(userId)})&status=in.(ringing,accepted)&order=created_at.desc&limit=10"
    val req = Request.Builder().url(url)
        .addHeader("apikey", SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .build()
    http.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not refresh calls: $raw")
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val row = arr.getJSONObject(i)
            YouCallSession(row.getString("id"), row.getString("caller_id"), row.getString("callee_id"), row.getString("call_type"), row.getString("status"))
        }
    }
}
