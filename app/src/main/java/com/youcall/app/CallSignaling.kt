package com.youcall.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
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

private const val CALL_SUPABASE_URL = "https://fvwepkpbyasvsezgkowt.supabase.co"
private const val CALL_SUPABASE_KEY = "sb_publishable_bh42qa7nYF65VAQadz0yow_qlPp0nYH"
private val callHttp = OkHttpClient.Builder().callTimeout(25, java.util.concurrent.TimeUnit.SECONDS).build()
private val callJsonType = "application/json; charset=utf-8".toMediaType()

private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

suspend fun createYouCall(callee: YouUser, me: YouUser, type: String, token: String): YouCallSession = withContext(Dispatchers.IO) {
    val payload = JSONObject()
        .put("caller_id", me.id)
        .put("callee_id", callee.id)
        .put("call_type", type)
        .put("status", "ringing")
    val req = Request.Builder()
        .url("$CALL_SUPABASE_URL/rest/v1/call_sessions?select=id,caller_id,callee_id,call_type,status")
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .addHeader("Prefer", "return=representation")
        .post(payload.toString().toRequestBody(callJsonType))
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Call request failed: $raw")
        val row = JSONArray(raw).getJSONObject(0)
        YouCallSession(row.getString("id"), row.getString("caller_id"), row.getString("callee_id"), row.getString("call_type"), row.getString("status"))
    }
}

suspend fun updateYouCall(id: String, status: String, token: String) = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url("$CALL_SUPABASE_URL/rest/v1/call_sessions?id=eq.${enc(id)}")
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .patch(JSONObject().put("status", status).toString().toRequestBody(callJsonType))
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not update call: $raw")
    }
}

suspend fun fetchYouCalls(userId: String, token: String): List<YouCallSession> = withContext(Dispatchers.IO) {
    val url = "$CALL_SUPABASE_URL/rest/v1/call_sessions?select=id,caller_id,callee_id,call_type,status&or=(caller_id.eq.${enc(userId)},callee_id.eq.${enc(userId)})&status=in.(ringing,accepted)&order=created_at.desc&limit=10"
    val req = Request.Builder().url(url)
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not refresh calls: $raw")
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val row = arr.getJSONObject(i)
            YouCallSession(row.getString("id"), row.getString("caller_id"), row.getString("callee_id"), row.getString("call_type"), row.getString("status"))
        }
    }
}


data class YouCallSignal(
    val offer: String?,
    val answer: String?,
    val candidates: JSONArray
)

suspend fun writeYouCallSdp(id: String, field: String, sdp: String, token: String) = withContext(Dispatchers.IO) {
    require(field == "offer" || field == "answer") { "Unsupported SDP field" }
    val req = Request.Builder()
        .url("$CALL_SUPABASE_URL/rest/v1/call_sessions?id=eq.${enc(id)}")
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .patch(JSONObject().put(field, sdp).toString().toRequestBody(callJsonType))
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not send call signal: $raw")
    }
}

suspend fun readYouCallSignal(id: String, token: String): YouCallSignal = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url("$CALL_SUPABASE_URL/rest/v1/call_sessions?id=eq.${enc(id)}&select=offer,answer,ice_candidates")
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not read call signal: $raw")
        val row = JSONArray(raw).optJSONObject(0) ?: JSONObject()
        YouCallSignal(row.optString("offer").takeIf { it.isNotBlank() && it != "null" },
            row.optString("answer").takeIf { it.isNotBlank() && it != "null" },
            row.optJSONArray("ice_candidates") ?: JSONArray())
    }
}

suspend fun appendYouCallCandidate(id: String, candidate: JSONObject, token: String) = withContext(Dispatchers.IO) {
    // Candidate list is re-read before writing. For production concurrency, replace
    // this REST append with an atomic database RPC.
    val current = readYouCallSignal(id, token).candidates
    val key = candidate.optString("sdpMid") + ":" + candidate.optInt("sdpMLineIndex") + ":" + candidate.optString("candidate")
    val exists = (0 until current.length()).any { i ->
        val item = current.optJSONObject(i)
        item != null && item.optString("sdpMid") + ":" + item.optInt("sdpMLineIndex") + ":" + item.optString("candidate") == key
    }
    if (!exists) current.put(candidate)
    val req = Request.Builder()
        .url("$CALL_SUPABASE_URL/rest/v1/call_sessions?id=eq.${enc(id)}")
        .addHeader("apikey", CALL_SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .patch(JSONObject().put("ice_candidates", current).toString().toRequestBody(callJsonType))
        .build()
    callHttp.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Could not send ICE candidate: $raw")
    }
}
