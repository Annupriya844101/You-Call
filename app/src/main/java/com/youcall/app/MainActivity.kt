package com.youcall.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF090A12)
private val Panel = Color(0xFF151725)
private val Purple = Color(0xFF8B5CF6)
private val Muted = Color(0xFF9699AD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { YouCallApp() }
    }
}

@Composable
fun YouCallApp() {
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var callTarget by remember { mutableStateOf<String?>(null) }
    val people = listOf("Aarav", "Priya", "Rahul", "Ananya", "Kabir")
    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg, surface = Panel)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            if (callTarget != null) {
                CallScreen(name = callTarget!!, onEnd = { callTarget = null })
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Purple, Color(0xFF4F46E5))), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Call, null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("YOU Call", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("SIM-free. Just connect.", fontSize = 12.sp, color = Muted)
                        }
                        Icon(Icons.Default.AccountCircle, "Profile", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(26.dp))
                    Text("Welcome to YOU Call 👋", color = Muted, fontSize = 14.sp)
                    Text("Who do you want to call?", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(20.dp))
                    OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search by YOU ID or username", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true, shape = RoundedCornerShape(18.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color(0xFF292C3D), focusedBorderColor = Purple, unfocusedContainerColor = Panel, focusedContainerColor = Panel))
                    Spacer(Modifier.height(22.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Quick contacts", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Your people", color = Purple, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                        people.take(4).forEachIndexed { i, name ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).clickable { callTarget = name }) {
                                Avatar(name, i)
                                Spacer(Modifier.height(7.dp))
                                Text(name, color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(25.dp))
                    Text(if (tab == 1) "Recent calls" else "People", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(people.filter { it.contains(query, true) || query.isBlank() }) { name ->
                            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).clickable { callTarget = name }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(name, people.indexOf(name))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("@${name.lowercase()}_you  ·  Demo contact", color = Muted, fontSize = 12.sp)
                                }
                                IconButton(onClick = { callTarget = name }) { Icon(Icons.Default.Call, "Call $name", tint = Purple) }
                                IconButton(onClick = { callTarget = name }) { Icon(Icons.Default.Videocam, "Video call $name", tint = Purple) }
                            }
                        }
                    }
                    NavigationBar(containerColor = Panel) {
                        NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.People, null) }, label = { Text("People") })
                        NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.History, null) }, label = { Text("Calls") })
                        NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Profile") })
                    }
                }
            }
        }
    }
}

@Composable
fun Avatar(name: String, index: Int) {
    val colors = listOf(Color(0xFF4F46E5), Color(0xFF0F766E), Color(0xFF9333EA), Color(0xFFBE185D), Color(0xFFB45309))
    Box(Modifier.size(48.dp).background(colors[index % colors.size], CircleShape), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
fun CallScreen(name: String, onEnd: () -> Unit) {
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF17152C), Bg))).padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(45.dp))
            Text("YOU Call", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(70.dp))
            Box(Modifier.size(120.dp).background(Brush.linearGradient(listOf(Purple, Color(0xFF3730A3))), CircleShape), contentAlignment = Alignment.Center) { Text(name.take(1), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(22.dp))
            Text(name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("UI preview · calling not connected", color = Muted, fontSize = 14.sp)
            Text("@${name.lowercase()}_you", color = Muted, fontSize = 13.sp)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                CallControl(if (muted) Icons.Default.MicOff else Icons.Default.Mic, if (muted) "Muted" else "Mute") { muted = !muted }
                CallControl(if (speaker) Icons.Default.VolumeUp else Icons.Default.VolumeDown, "Speaker") { speaker = !speaker }
                CallControl(Icons.Default.Videocam, "Video") { }
            }
            Spacer(Modifier.height(35.dp))
            FilledIconButton(onClick = onEnd, modifier = Modifier.size(70.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE53950))) { Icon(Icons.Default.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun CallControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(onClick = onClick, modifier = Modifier.size(58.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Panel)) { Icon(icon, label, tint = Color.White) }
        Spacer(Modifier.height(7.dp))
        Text(label, color = Muted, fontSize = 11.sp)
    }
}
