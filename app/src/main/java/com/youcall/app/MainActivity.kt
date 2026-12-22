package com.youcall.app

import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import com.google.firebase.messaging.FirebaseMessaging
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val SUPABASE_URL = "https://fvwepkpbyasvsezgkowt.supabase.co"
private const val SUPABASE_KEY = "sb_publishable_bh42qa7nYF65VAQadz0yow_qlPp0nYH"
private val http = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).build()
private val jsonType = "application/json; charset=utf-8".toMediaType()
private val Bg = Color(0xFF090A12)
private val Panel = Color(0xFF151725)
private val Purple = Color(0xFF9B7BFF)
private val Muted = Color(0xFF9699AD)

data class YouUser(val id: String, val username: String, val displayName: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4101)
        }
        setContent { YouCallApp() }
    }
}

private fun request(path: String, method: String = "GET", body: String? = null, token: String? = null, extra: Map<String,String> = emptyMap()): JSONObject {
    val builder = Request.Builder().url("$SUPABASE_URL$path")
        .addHeader("apikey", SUPABASE_KEY)
        .addHeader("Authorization", "Bearer ${token ?: SUPABASE_KEY}")
        .addHeader("Content-Type", "application/json")
    extra.forEach { (k,v) -> builder.addHeader(k,v) }
    val rb = body?.toRequestBody(jsonType)
    val req = when(method) {
        "POST" -> builder.post(rb ?: "{}".toRequestBody(jsonType)).build()
        "PATCH" -> builder.patch(rb ?: "{}".toRequestBody(jsonType)).build()
        else -> builder.get().build()
    }
    http.newCall(req).execute().use { res ->
        val raw = res.body?.string().orEmpty()
        if (!res.isSuccessful) {
            val message = try { JSONObject(raw).optString("msg").ifBlank { JSONObject(raw).optString("message").ifBlank { raw } } } catch (_: Exception) { raw }
            throw Exception(message.ifBlank { "Server error ${res.code}" })
        }
        return if (raw.isBlank()) JSONObject() else try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("raw", raw) }
    }
}

private suspend fun auth(username: String, password: String, create: Boolean): Pair<YouUser, String> = withContext(Dispatchers.IO) {
    val safe = username.trim().lowercase()
    require(safe.matches(Regex("[a-z0-9_]{3,24}"))) { "Username 3–24 characters: a-z, 0-9, underscore." }
    require(password.length >= 8) { "Password must be at least 8 characters." }
    val emailAlias = "$safe@youcall.app"
    val payload = JSONObject().put("email", emailAlias).put("password", password)
    val result = request(if (create) "/auth/v1/signup" else "/auth/v1/token?grant_type=password", "POST", payload.toString())
    val token = result.optString("access_token")
    val userObj = result.optJSONObject("user") ?: result
    val id = userObj.optString("id")
    if (token.isBlank() || id.isBlank()) {
        throw Exception("Account request received. Email confirmation may be enabled. Project owner must disable email confirmations in Supabase Auth settings before username-only signup can finish.")
    }
    if (create) {
        val profile = JSONObject().put("id", id).put("username", safe).put("display_name", safe)
        request("/rest/v1/profiles", "POST", profile.toString(), token, mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
    }
    Pair(YouUser(id, safe, safe), token)
}

private suspend fun findUsers(query: String, token: String): List<YouUser> = withContext(Dispatchers.IO) {
    val q = URLEncoder.encode(query.trim(), "UTF-8")
    val path = "/rest/v1/profiles?select=id,username,display_name&username=ilike.*$q*&order=username.asc&limit=40"
    val builder = Request.Builder().url("$SUPABASE_URL$path")
        .addHeader("apikey", SUPABASE_KEY).addHeader("Authorization", "Bearer $token")
    http.newCall(builder.build()).execute().use { res ->
        val raw = res.body?.string().orEmpty()
        if (!res.isSuccessful) throw Exception("Could not search users: $raw")
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            YouUser(o.optString("id"), o.optString("username"), o.optString("display_name"))
        }
    }
}


private suspend fun registerPushToken(userId: String, token: String, fcmToken: String) = withContext(Dispatchers.IO) {
    val payload = JSONObject().put("token", fcmToken).put("user_id", userId).put("platform", "android")
    val req = Request.Builder()
        .url("$SUPABASE_URL/rest/v1/device_tokens?on_conflict=token")
        .addHeader("apikey", SUPABASE_KEY)
        .addHeader("Authorization", "Bearer $token")
        .addHeader("Content-Type", "application/json")
        .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
        .post(payload.toString().toRequestBody(jsonType))
        .build()
    http.newCall(req).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception("Push token registration failed: $raw")
    }
}

@Composable
fun YouCallApp() {
    var user by remember { mutableStateOf<YouUser?>(null) }
    var token by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var createMode by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var people by remember { mutableStateOf<List<YouUser>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var activeSession by remember { mutableStateOf<YouCallSession?>(null) }
    var tab by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var mediaPeer by remember { mutableStateOf<YouCallAudioPeer?>(null) }
    var mediaCallId by remember { mutableStateOf<String?>(null) }
    var remoteOfferApplied by remember { mutableStateOf(false) }
    var remoteAnswerApplied by remember { mutableStateOf(false) }
    var micGranted by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (!granted) message = "Microphone permission is required for voice calls."
    }

    LaunchedEffect(activeSession?.id, activeSession?.status, token, micGranted) {
        val call = activeSession ?: return@LaunchedEffect
        val isCaller = call.callerId == user?.id
        if (call.status == "ended" || call.status == "rejected" || call.status == "missed") {
            mediaPeer?.close()
            mediaPeer = null
            mediaCallId = null
            remoteOfferApplied = false
            remoteAnswerApplied = false
            return@LaunchedEffect
        }
        if (!micGranted) return@LaunchedEffect
        if (!isCaller && call.status != "accepted") return@LaunchedEffect
        if (mediaCallId != call.id) {
            mediaPeer?.close()
            mediaCallId = call.id
            remoteOfferApplied = false
            remoteAnswerApplied = false
            mediaPeer = YouCallAudioPeer(
                context,
                onLocalSdp = { sdp -> scope.launch {
                    try { writeYouCallSdp(call.id, if (sdp.type == org.webrtc.SessionDescription.Type.OFFER) "offer" else "answer", sdp.description, token) }
                    catch (e: Exception) { message = e.message ?: "Could not send audio signal" }
                } },
                onLocalIce = { ice -> scope.launch {
                    try {
                        appendYouCallCandidate(call.id, JSONObject()
                            .put("sdpMid", ice.sdpMid)
                            .put("sdpMLineIndex", ice.sdpMLineIndex)
                            .put("candidate", ice.sdp)
                            .put("from", user?.id ?: ""), token)
                    } catch (e: Exception) { message = e.message ?: "Could not send network candidate" }
                } },
                onState = { state -> scope.launch { message = state } }
            )
            if (isCaller) mediaPeer?.createOffer()
        }
        while (activeSession?.id == call.id && activeSession?.status != "ended" && activeSession?.status != "rejected") {
            try {
                val signal = readYouCallSignal(call.id, token)
                val peer = mediaPeer
                if (!isCaller && call.status == "accepted" && signal.offer != null && signal.answer == null) {
                    // Accept the caller offer once; the answer is written by the SDP callback.
                    if (!remoteOfferApplied) {
                        remoteOfferApplied = true
                        peer?.acceptOffer(signal.offer)
                    }
                } else if (isCaller && signal.answer != null && !remoteAnswerApplied) {
                    remoteAnswerApplied = true
                    peer?.acceptAnswer(signal.answer)
                }
                for (i in 0 until signal.candidates.length()) {
                    val item = signal.candidates.optJSONObject(i) ?: continue
                    // Never feed our own locally-generated ICE candidates back as remote.
                    if (item.optString("from") == (user?.id ?: "")) continue
                    peer?.addRemoteCandidate(org.webrtc.IceCandidate(
                        item.optString("sdpMid"),
                        item.optInt("sdpMLineIndex"),
                        item.optString("candidate")
                    ))
                }
            } catch (e: Exception) { message = e.message ?: "Audio connection error" }
            kotlinx.coroutines.delay(1200)
        }
    }

    LaunchedEffect(user?.id, token) {
        val signedInUser = user
        if (signedInUser != null && token.isNotBlank()) {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                if (fcmToken.isNotBlank()) scope.launch {
                    try { registerPushToken(signedInUser.id, token, fcmToken) }
                    catch (e: Exception) { message = e.message ?: "Could not register push notifications" }
                }
            }
        }
        while (user != null && token.isNotBlank()) {
            try {
                val sessions = fetchYouCalls(user!!.id, token)
                val current = activeSession
                activeSession = current?.let { old -> sessions.firstOrNull { it.id == old.id } } 
                    ?: sessions.firstOrNull { it.calleeId == user!!.id && it.status == "ringing" }
                if (activeSession?.status == "ended" || activeSession?.status == "rejected" || activeSession?.status == "missed") activeSession = null
            } catch (_: Exception) { }
            kotlinx.coroutines.delay(3000)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg, surface = Panel)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            if (user == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(58.dp).background(Brush.linearGradient(listOf(Purple, Color(0xFF5141B8))), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Call, null, tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(22.dp))
                    Image(painter = painterResource(R.drawable.you_call_logo), contentDescription = "YOU Call logo", modifier = Modifier.fillMaxWidth().height(190.dp), contentScale = ContentScale.Fit)
                    Text("Your username. Your connection.", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(34.dp))
                    Text(if (createMode) "Create your YOU ID" else "Welcome back", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(18.dp))
                    OutlinedTextField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' } }, Modifier.fillMaxWidth(), label = { Text("Username / YOU ID") }, leadingIcon = { Icon(Icons.Default.AlternateEmail, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password (8+ characters)") }, leadingIcon = { Icon(Icons.Default.Lock, null) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = {
                        if (!busy) scope.launch {
                            busy = true; message = ""
                            try {
                                val result = auth(username, password, createMode)
                                user = result.first
                                token = result.second
                                message = "Signed in successfully"
                            } catch (e: Exception) { message = e.message ?: "Something went wrong" }
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White) else Text(if (createMode) "Create account" else "Login", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { createMode = !createMode; message = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(if (createMode) "Already have an account? Login" else "New to YOU Call? Create account", color = Purple)
                    }
                    if (message.isNotBlank()) Text(message, color = Color(0xFFFFA6A6), fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("No SIM or phone number required. Internet connection is needed.", color = Muted, fontSize = 12.sp)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(24.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("YOU Call", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Signed in as @${user!!.username}", color = Muted, fontSize = 13.sp)
                        }
                        IconButton(onClick = { mediaPeer?.close(); mediaPeer = null; mediaCallId = null; remoteOfferApplied = false; user = null; token = ""; password = ""; people = emptyList() }) { Icon(Icons.Default.Logout, "Logout", tint = Purple) }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text("Find your people", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Search using their unique YOU ID", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(18.dp))
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search username") }, leadingIcon = { Icon(Icons.Default.Search, null) }, trailingIcon = {
                        IconButton(onClick = {
                            if (query.isNotBlank()) scope.launch {
                                busy = true; message = ""
                                try { people = findUsers(query, token) } catch (e: Exception) { message = e.message ?: "Search failed" }
                                busy = false
                            }
                        }) { Icon(Icons.Default.ArrowForward, "Search", tint = Purple) }
                    }, singleLine = true, shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(14.dp))
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (message.isNotBlank()) Text(message, color = Muted, fontSize = 12.sp)
                    activeSession?.let { call ->
                        val incoming = call.calleeId == user!!.id && call.status == "ringing"
                        Row(Modifier.fillMaxWidth().background(Color(0xFF25213A), RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (incoming) "Incoming ${call.callType} call" else if (call.status == "accepted") "Call accepted" else "Calling…", color = Color.White, fontWeight = FontWeight.Bold)
                                Text(if (incoming) "Someone is calling your YOU ID" else "Call status: ${call.status}", color = Muted, fontSize = 12.sp)
                            }
                            if (incoming) {
                                IconButton(onClick = { if (checkSelfPermissionCompat(context, android.Manifest.permission.RECORD_AUDIO)) { micGranted = true; scope.launch { try { updateYouCall(call.id, "accepted", token); activeSession = call.copy(status = "accepted"); message = "Connecting audio…" } catch (e: Exception) { message = e.message ?: "Action failed" } } } else micPermission.launch(android.Manifest.permission.RECORD_AUDIO) }) { Icon(Icons.Default.Call, "Accept", tint = Color(0xFF65D99A)) }
                                IconButton(onClick = { scope.launch { try { updateYouCall(call.id, "rejected", token); activeSession = null } catch (e: Exception) { message = e.message ?: "Action failed" } } }) { Icon(Icons.Default.CallEnd, "Reject", tint = Color(0xFFFF8585)) }
                            } else {
                                IconButton(onClick = { scope.launch { try { updateYouCall(call.id, "ended", token); activeSession = null } catch (e: Exception) { message = e.message ?: "Could not end call" } } }) { Icon(Icons.Default.CallEnd, "End call", tint = Color(0xFFFF8585)) }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(people) { p ->
                            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(46.dp).background(Purple.copy(alpha = .22f), CircleShape), contentAlignment = Alignment.Center) {
                                    Text(p.username.take(1).uppercase(), color = Purple, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.displayName.ifBlank { p.username }, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("@${p.username}", color = Muted, fontSize = 12.sp)
                                }
                                FilledTonalIconButton(onClick = {
                                    scope.launch {
                                        try { if (checkSelfPermissionCompat(context, android.Manifest.permission.RECORD_AUDIO)) { micGranted = true; activeSession = createYouCall(p, user!!, "voice", token); message = "Calling @${p.username}…" } else { micPermission.launch(android.Manifest.permission.RECORD_AUDIO); message = "Allow microphone, then tap Voice Call again." } }
                                        catch (e: Exception) { message = e.message ?: "Could not start call" }
                                    }
                                }) { Icon(Icons.Default.Call, "Voice call") }
                                Spacer(Modifier.width(6.dp))
                                FilledTonalIconButton(onClick = {
                                    scope.launch {
                                        try { message = "Video calling is not enabled in this update yet. Voice connection is being integrated." }
                                        catch (e: Exception) { message = e.message ?: "Could not start call" }
                                    }
                                }) { Icon(Icons.Default.Videocam, "Video call") }
                            }
                        }
                        if (people.isEmpty()) item {
                            Box(Modifier.fillMaxWidth().padding(top = 36.dp), contentAlignment = Alignment.Center) {
                                Text("Search a username to find a YOU Call user.", color = Muted)
                            }
                        }
                    }
                    NavigationBar(containerColor = Panel) {
                        NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.People, null) }, label = { Text("People") })
                        NavigationBarItem(selected = tab == 1, onClick = { tab = 1; message = "Call history will appear after calling is enabled." }, icon = { Icon(Icons.Default.History, null) }, label = { Text("Calls") })
                        NavigationBarItem(selected = tab == 2, onClick = { tab = 2; message = "YOU ID: @${user!!.username}" }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Profile") })
                    }
                }
            }
        }
    }
}


private fun checkSelfPermissionCompat(context: android.content.Context, permission: String): Boolean =
    androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
