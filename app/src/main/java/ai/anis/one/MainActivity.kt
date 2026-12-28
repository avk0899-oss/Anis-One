package ai.anis.one

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val BrandRed = Color(0xFFE31837)
private val Ink = Color(0xFF202124)
private val Soft = Color(0xFFF7F7F8)
data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AnisOneApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnisOneApp() {
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<ChatLine>() }
    val scope = rememberCoroutineScope()
    MaterialTheme(colorScheme = lightColorScheme(primary = BrandRed, background = Color.White, surface = Color.White, onSurface = Ink)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).background(BrandRed, CircleShape), contentAlignment = Alignment.Center) {
                                Text("A", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("ANIS ONE", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("One Intelligence. Infinite Possibilities.", fontSize = 10.sp, color = Color.Gray)
                            }
                        }
                    },
                    navigationIcon = { IconButton(onClick = { showMenu = !showMenu }) { Icon(Icons.Default.Menu, contentDescription = "Menu") } },
                    actions = { IconButton(onClick = { lines.clear() }) { Icon(Icons.Default.Add, contentDescription = "New chat", tint = BrandRed) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
            },
            bottomBar = {
                Surface(shadowElevation = 8.dp, color = Color.White) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = input, onValueChange = { input = it },
                            modifier = Modifier.weight(1f).background(Soft, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                            enabled = !busy, maxLines = 5,
                            decorationBox = { inner -> if (input.isEmpty()) Text("Message ANIS ONE...", color = Color.Gray); inner() }
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                val question = input.trim()
                                if (question.isNotEmpty() && !busy) {
                                    lines.add(ChatLine(question, true)); input = ""; busy = true
                                    scope.launch {
                                        try { lines.add(ChatLine(AnisApi.sendMessage(question), false)) }
                                        catch (e: Exception) { lines.add(ChatLine("Connection error: ${e.message ?: "Please try again."}", false)) }
                                        finally { busy = false }
                                    }
                                }
                            },
                            enabled = input.isNotBlank() && !busy,
                            modifier = Modifier.size(48.dp).background(if (input.isNotBlank() && !busy) BrandRed else Color.LightGray, CircleShape)
                        ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White) }
                    }
                }
            },
            containerColor = Color.White
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (showMenu) {
                    Column(Modifier.fillMaxWidth().background(Soft).padding(16.dp)) {
                        Text("ANIS ONE", fontWeight = FontWeight.Bold, color = BrandRed)
                        Text("Chat is connected through your secure Cloudflare Worker.")
                        TextButton(onClick = { showMenu = false }) { Text("Close") }
                    }
                } else if (lines.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(68.dp).background(BrandRed, CircleShape), contentAlignment = Alignment.Center) {
                            Text("A", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("Welcome to ANIS ONE", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Spacer(Modifier.height(8.dp))
                        Text("What would you like to explore today?", color = Color.Gray)
                        Spacer(Modifier.height(24.dp))
                        listOf("Explain a difficult topic", "Help me write something", "Research an idea").forEach { suggestion ->
                            OutlinedButton(onClick = { input = suggestion }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(14.dp)) {
                                Text(suggestion, color = Ink)
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize().background(Color.White), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(lines) { line ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                                Surface(color = if (line.fromUser) Color(0xFFFCE9ED) else Soft, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                                    Text(line.text, Modifier.padding(14.dp), color = Ink, lineHeight = 22.sp)
                                }
                            }
                        }
                        if (busy) item { Text("ANIS ONE is thinking...", color = BrandRed, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}