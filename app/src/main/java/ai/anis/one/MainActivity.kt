package ai.anis.one

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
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
    var selectedPage by remember { mutableStateOf("Home") }
    val lines = remember { mutableStateListOf<ChatLine>() }
    val scope = rememberCoroutineScope()

    fun sendMessage(questionText: String) {
        val question = questionText.trim()
        if (question.isNotEmpty() && !busy) {
            lines.add(ChatLine(question, true))
            input = ""
            selectedPage = "Chat"
            busy = true
            scope.launch {
                try {
                    lines.add(ChatLine(AnisApi.sendMessage(question), false))
                } catch (e: Exception) {
                    lines.add(ChatLine("Connection error: ${e.message ?: "Please try again."}", false))
                } finally {
                    busy = false
                }
            }
        }
    }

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
                    navigationIcon = {
                        IconButton(onClick = { selectedPage = if (selectedPage == "Menu") "Home" else "Menu" }) {
                            Icon(if (selectedPage == "Menu") Icons.Default.ArrowBack else Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    actions = {
                        IconButton(onClick = { lines.clear(); selectedPage = "Chat" }) {
                            Icon(Icons.Default.Add, contentDescription = "New chat", tint = BrandRed)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
            },
            bottomBar = {
                if (selectedPage == "Chat") {
                    Surface(shadowElevation = 8.dp, color = Color.White) {
                        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = input, onValueChange = { input = it },
                                modifier = Modifier.weight(1f).background(Soft, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                                enabled = !busy, maxLines = 5,
                                decorationBox = { inner -> if (input.isEmpty()) Text("Message ANIS ONE...", color = Color.Gray); inner() }
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = { sendMessage(input) }, enabled = input.isNotBlank() && !busy,
                                modifier = Modifier.size(48.dp).background(if (input.isNotBlank() && !busy) BrandRed else Color.LightGray, CircleShape)
                            ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White) }
                        }
                    }
                }
            },
            containerColor = Color.White
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when (selectedPage) {
                    "Menu" -> MenuPage(onSelect = { selectedPage = it })
                    "Home" -> HomePage(onSelect = { selectedPage = it })
                    "Chat" -> ChatPage(lines = lines, busy = busy, onSuggestion = { sendMessage(it) })
                    "History" -> HistoryPage(lines = lines, onOpen = { selectedPage = "Chat" })
                    "Plans" -> PlansPage()
                    "Profile" -> InfoPage("Your Profile", "Account sign-in, profile details and preferences will be connected in the account setup phase.", listOf("Create account", "Sign in", "Language settings", "Privacy and security"))
                    "Search" -> InfoPage("Web Search", "Search the live internet and review useful sources. Search provider integration is pending.", listOf("Live web results — coming soon", "Source links and citations", "Recent information"))
                    "Deep Research" -> InfoPage("Deep Research", "Multi-step research with source checking, summaries and a final report. Research API integration is pending.", listOf("Research question", "Multiple sources", "Evidence-based report", "Export report"))
                    "Files" -> InfoPage("File Upload", "Upload and ask questions about documents. File picker and document processing are not connected yet.", listOf("PDF documents", "Word documents", "Images and notes", "Ask questions about files"))
                    "Voice" -> InfoPage("Voice Assistant", "Voice input and spoken AI replies will be added in the voice integration phase.", listOf("Talk to ANIS ONE", "Speech to text", "Read answers aloud"))
                    "Images" -> InfoPage("AI Images", "Create images from text prompts. Image generation provider is not connected yet.", listOf("Text to image", "Image prompt ideas", "Generated image gallery"))
                    "Admin" -> InfoPage("Admin Dashboard", "Admin tools are planned. Secure administrator authentication and server-side access controls are required.", listOf("User overview", "Usage and limits", "Plans and subscriptions", "Service status"))
                    else -> InfoPage(selectedPage, "This ANIS ONE module is part of the product roadmap.", listOf("AI assistance", "Guides and learning", "Personalized tools"))
                }
            }
        }
    }
}

@Composable
private fun HomePage(onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(64.dp).background(BrandRed, CircleShape), contentAlignment = Alignment.Center) {
            Text("A", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Text("Welcome to ANIS ONE", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("One Intelligence. Infinite Possibilities.", color = Color.Gray)
        Spacer(Modifier.height(22.dp))
        Text("What would you like to do?", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        val features = listOf(
            "AI Chat" to "Chat", "Web Search" to "Search",
            "Deep Research" to "Deep Research", "Upload Files" to "Files",
            "AI Images" to "Images", "Voice Assistant" to "Voice",
            "Chat History" to "History", "Plans & Pricing" to "Plans"
        )
        features.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    FeatureTile(item.first, Modifier.weight(1f)) { onSelect(item.second) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Explore ANIS ONE", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        val modules = listOf("Learn", "Career", "Health", "Finance", "Connect", "Business", "Life", "Humanity", "Future")
        modules.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { name -> OutlinedButton(onClick = { onSelect(name) }, modifier = Modifier.weight(1f)) { Text(name, fontSize = 11.sp) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { onSelect("Profile") }, modifier = Modifier.fillMaxWidth()) { Text("Profile & Settings") }
        OutlinedButton(onClick = { onSelect("Admin") }, modifier = Modifier.fillMaxWidth()) { Text("Admin Dashboard") }
        Text("Some tools are preview screens until their services are connected.", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun FeatureTile(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier = modifier.height(82.dp).clickable { onClick() }, shape = RoundedCornerShape(16.dp), color = Soft, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("Open tool  ›", color = BrandRed, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MenuPage(onSelect: (String) -> Unit) {
    val pages = listOf("Home", "Chat", "Search", "Deep Research", "Files", "Voice", "Images", "History", "Plans", "Profile", "Admin")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("ANIS ONE MENU", color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(12.dp))
        pages.forEach { page ->
            TextButton(onClick = { onSelect(page) }, modifier = Modifier.fillMaxWidth()) {
                Text(page, modifier = Modifier.fillMaxWidth(), color = Ink)
            }
            HorizontalDivider(color = Soft)
        }
    }
}

@Composable
private fun ChatPage(lines: List<ChatLine>, busy: Boolean, onSuggestion: (String) -> Unit) {
    if (lines.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Start a conversation", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Ask ANIS ONE anything.", color = Color.Gray)
            Spacer(Modifier.height(18.dp))
            listOf("Explain a difficult topic", "Help me write something", "Research an idea").forEach { suggestion ->
                OutlinedButton(onClick = { onSuggestion(suggestion) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(suggestion, color = Ink) }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            lines.forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                    Surface(color = if (line.fromUser) Color(0xFFFCE9ED) else Soft, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                        Text(line.text, Modifier.padding(14.dp), color = Ink, lineHeight = 22.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (busy) Text("ANIS ONE is thinking...", color = BrandRed, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HistoryPage(lines: List<ChatLine>, onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Chat History", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Current session messages: ${lines.size}", color = Color.Gray)
        Spacer(Modifier.height(16.dp))
        if (lines.isEmpty()) Text("No conversations yet. Start a new chat to see messages here.")
        else {
            Text("Current conversation", fontWeight = FontWeight.SemiBold)
            lines.take(4).forEach { Text((if (it.fromUser) "You: " else "ANIS ONE: ") + it.text.take(90), modifier = Modifier.padding(vertical = 6.dp)) }
            Button(onClick = onOpen, colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Open conversation") }
        }
        Text("Cloud sync and saved chat history will require database setup.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp))
    }
}

@Composable
private fun PlansPage() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("Choose your plan", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Draft pricing — payments are not active yet.", color = Color.Gray)
        Spacer(Modifier.height(14.dp))
        PlanCard("Free", "$0", listOf("5 AI messages per day", "Basic AI chat", "Ads supported"))
        PlanCard("Premium", "$4.99 / month", listOf("100 AI messages per day", "No ads", "Advanced tools"))
        PlanCard("Pro", "$9.99 / month", listOf("300 AI messages per day", "No ads", "Priority access"))
        Text("Subscriptions will be enabled after Google Play Billing and server-side plan validation are configured.", color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable
private fun PlanCard(name: String, price: String, details: List<String>) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = Soft)) {
        Column(Modifier.padding(16.dp)) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(price, color = BrandRed, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            details.forEach { Text("• $it", modifier = Modifier.padding(top = 4.dp)) }
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("Coming soon") }
        }
    }
}

@Composable
private fun InfoPage(title: String, description: String, items: List<String>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text(description, color = Color.Gray, lineHeight = 22.sp)
        Spacer(Modifier.height(18.dp))
        items.forEach { item ->
            Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Soft)) {
                Text(item, Modifier.padding(16.dp), color = Ink)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Status: Preview / integration pending", color = BrandRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
