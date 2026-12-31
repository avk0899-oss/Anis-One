package ai.anis.one

import android.os.Bundle
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import android.util.Base64
import java.util.zip.ZipInputStream
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.android.ump.ConsentInformation
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ANIS ONE visual system: signature red, deep navy, soft neutral surfaces.
private const val ANIS_REWARDED_AD_UNIT_ID = "ca-app-pub-5972426963514709/7582515384"
private const val FREE_DAILY_AI_MESSAGES = 5
private const val MAX_REWARDED_ADS_PER_DAY = 10
private const val MESSAGES_PER_REWARDED_AD = 5
private val adsConsentReady = mutableStateOf(false)
private val adsPrivacyOptionsRequired = mutableStateOf(false)

private val BrandRed = Color(0xFFE31837)
private val BrandRedDark = Color(0xFFB91432)
private val Ink = Color(0xFF202123)
private val Muted = Color(0xFF6B7280)
private val Soft = Color(0xFFF7F7F8)
private val Border = Color(0xFFE5E7EB)
private val SoftRed = Color(0xFFFFF1F3)

data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AnisOneApp() }
        val consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val consentParameters = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this,
            consentParameters,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                    adsConsentReady.value = consentInformation.canRequestAds()
                    adsPrivacyOptionsRequired.value = consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    if (adsConsentReady.value) MobileAds.initialize(this)
                }
            },
            {
                adsConsentReady.value = consentInformation.canRequestAds()
                adsPrivacyOptionsRequired.value = consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                if (adsConsentReady.value) MobileAds.initialize(this)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnisOneApp() {
    var input by remember { mutableStateOf("") }
    val context = LocalContext.current
    val modelPrefs = remember { context.getSharedPreferences("anis_one", android.content.Context.MODE_PRIVATE) }
    var selectedModel by remember { mutableStateOf(modelPrefs.getString("selected_model", "Gemini") ?: "Gemini") }
    val usageDay = remember { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()) }
    LaunchedEffect(Unit) {
        if (modelPrefs.getString("usage_day", "") != usageDay) {
            modelPrefs.edit().putString("usage_day", usageDay)
                .putInt("free_messages_used", 0).putInt("rewarded_ads_today", 0).apply()
        }
    }
    var freeMessagesUsed by remember { mutableIntStateOf(if (modelPrefs.getString("usage_day", "") == usageDay) modelPrefs.getInt("free_messages_used", 0) else 0) }
    var bonusMessages by remember { mutableIntStateOf(modelPrefs.getInt("bonus_messages", 0)) }
    var rewardedAdsToday by remember { mutableIntStateOf(if (modelPrefs.getString("usage_day", "") == usageDay) modelPrefs.getInt("rewarded_ads_today", 0) else 0) }
    var busy by remember { mutableStateOf(false) }
    var selectedPage by remember { mutableStateOf("Home") }
    val lines = remember {
        mutableStateListOf<ChatLine>().apply {
            val saved = context.getSharedPreferences("anis_one", android.content.Context.MODE_PRIVATE).getString("chat_history", "[]")
            try {
                val array = JSONArray(saved)
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(ChatLine(item.optString("text"), item.optBoolean("user")))
                }
            } catch (_: Exception) { }
        }
    }
    LaunchedEffect(lines.size) {
        val array = JSONArray()
        lines.takeLast(300).forEach { line ->
            array.put(JSONObject().put("text", line.text).put("user", line.fromUser))
        }
        context.getSharedPreferences("anis_one", android.content.Context.MODE_PRIVATE)
            .edit().putString("chat_history", array.toString()).apply()
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) input = spoken
        }
    }
    val scope = rememberCoroutineScope()

    fun sendMessage(text: String, model: String = selectedModel) {
        val question = text.trim()
        if (question.isEmpty() || busy) return
        if (FirebaseAuth.getInstance().currentUser == null) {
            lines.add(ChatLine("Please sign in or create a free ANIS ONE account in Profile before using AI services.", false))
            selectedPage = "Profile"
            return
        }
        if (freeMessagesUsed >= FREE_DAILY_AI_MESSAGES && bonusMessages <= 0) {
            lines.add(ChatLine("Your 5 free AI messages for today are used. Go to Home and choose “Watch a rewarded video” to earn 5 extra messages.", false))
            selectedPage = "Home"
            return
        }
        val useBonusMessage = freeMessagesUsed >= FREE_DAILY_AI_MESSAGES
        lines.add(ChatLine(question, true))
        input = ""
        selectedPage = "Chat"
        busy = true
        scope.launch {
            try {
                lines.add(ChatLine(AnisApi.sendMessage(question, model), false))
                if (useBonusMessage) {
                    bonusMessages = (bonusMessages - 1).coerceAtLeast(0)
                    modelPrefs.edit().putInt("bonus_messages", bonusMessages).apply()
                } else {
                    freeMessagesUsed += 1
                    modelPrefs.edit().putString("usage_day", usageDay).putInt("free_messages_used", freeMessagesUsed).apply()
                }
            } catch (e: Exception) {
                lines.add(ChatLine("ANIS ONE could not get a response. ${e.message ?: "Please check your internet connection and try again."}", false))
            } finally {
                busy = false
            }
        }
    }

    // Keep Android's real font scale so text remains readable and respects accessibility settings.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, LocalDensity.current.fontScale)) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = BrandRed,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE6EB),
            onPrimaryContainer = BrandRedDark,
            secondary = Ink,
            onSecondary = Color.White,
            background = Soft,
            surface = Color.White,
            onSurface = Ink,
            surfaceVariant = Soft,
            onSurfaceVariant = Muted,
            outline = Border
        ),
        typography = Typography(
            displayLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
            displayMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
            headlineLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
            headlineMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp),
            headlineSmall = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
            titleLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 25.sp),
            titleMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
            titleSmall = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            bodyLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
            bodySmall = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
            labelSmall = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)
        )
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painter = painterResource(id = R.drawable.anis_logo_foreground), contentDescription = "ANIS ONE red knot logo", modifier = Modifier.size(38.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("ANIS", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Ink, letterSpacing = 0.2.sp)
                                    Text(" ONE", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = BrandRed, letterSpacing = 0.2.sp)
                                }
                                Text("One Intelligence. Infinite Possibilities.", fontSize = 10.sp, color = Muted, maxLines = 1)
                            }
                        }
                    },
                    navigationIcon = {},
                    actions = {
                        Surface(
                            onClick = { selectedPage = "Plans" },
                            shape = RoundedCornerShape(22.dp),
                            color = SoftRed,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = BrandRed, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Pro", color = BrandRedDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(onClick = { selectedPage = "Profile" }) {
                            Icon(Icons.Default.AccountCircle, contentDescription = "Profile", tint = Ink, modifier = Modifier.size(27.dp))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
            },
            bottomBar = {
                Column {
                    if (selectedPage == "Chat") {
                        Surface(shadowElevation = 5.dp, color = Color.White) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicTextField(
                                    value = input, onValueChange = { input = it },
                                    modifier = Modifier.weight(1f).background(Soft, RoundedCornerShape(25.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                                    enabled = !busy, maxLines = 4,
                                    decorationBox = { inner -> if (input.isEmpty()) Text("Message ANIS ONE...", color = Muted, fontSize = 14.sp); inner() }
                                )
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = {
                                    val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ANIS ONE")
                                    }
                                    try { speechLauncher.launch(voiceIntent) } catch (_: Exception) { }
                                }) {
                                    Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = BrandRed)
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { sendMessage(input) },
                                    enabled = input.isNotBlank() && !busy,
                                    modifier = Modifier.size(46.dp).background(if (input.isNotBlank() && !busy) BrandRed else Color.LightGray, CircleShape)
                                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White) }
                            }
                        }
                    }
                    NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                        val tabs = listOf(
                            Triple("Home", Icons.Default.Home, "Home"),
                            Triple("Chat", Icons.Default.ChatBubbleOutline, "Chat"),
                            Triple("Explore", Icons.Default.Explore, "Explore"),
                            Triple("History", Icons.Default.History, "History"),
                            Triple("Profile", Icons.Default.PersonOutline, "Profile")
                        )
                        tabs.forEach { (label, icon, page) ->
                            NavigationBarItem(
                                selected = selectedPage == page || (page == "Explore" && selectedPage !in listOf("Home", "Chat", "History", "Profile", "Menu")),
                                onClick = { selectedPage = page },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, fontSize = 10.sp) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = BrandRed, selectedTextColor = BrandRed, indicatorColor = Color(0xFFFFE9ED))
                            )
                        }
                    }
                }
            },
            containerColor = Color.White
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when (selectedPage) {
                    "Menu" -> MenuPage(onSelect = { selectedPage = it })
                    "Home" -> HomePage(
                        onSelect = { selectedPage = it },
                        bonusMessages = bonusMessages,
                        rewardedAdsToday = rewardedAdsToday,
                        onRewardEarned = {
                            bonusMessages += MESSAGES_PER_REWARDED_AD
                            rewardedAdsToday += 1
                            modelPrefs.edit().putInt("bonus_messages", bonusMessages)
                                .putInt("rewarded_ads_today", rewardedAdsToday).apply()
                        }
                    )
                    "Chat" -> ChatPage(lines, busy, selectedModel, { model ->
                        selectedModel = model
                        modelPrefs.edit().putString("selected_model", model).apply()
                    }) { sendMessage(it) }
                    "Explore" -> ExplorePage(onSelect = { selectedPage = it })
                    "History" -> HistoryPage(lines) { selectedPage = "Chat" }
                    "Plans" -> PlansPage()
                    "Profile" -> ProfilePage(lines)
                    "Search" -> ToolQueryPage("Web Search", "search", "Search the web for current information and source links.")
                    "Deep Research" -> ToolQueryPage("Deep Research", "research", "Create a structured report using web sources and citations.")
                    "News" -> ToolQueryPage("News", "news", "Find recent news articles related to your topic.")
                    "Files" -> FileLibraryPage(onUseText = { content ->
                        sendMessage("Please analyze this document and answer based on its contents:\n\n$content")
                    })
                    "Voice" -> VoicePage(onStart = { selectedPage = "Chat" })
                    "Images" -> ImageStudioPage()
                    "Admin" -> AdminPage()
                    "Learn" -> ModulePage("Learn", "Learn new skills with guided explanations, study plans and practice.") { sendMessage(it) }
                    "Career" -> ModulePage("Career", "Explore careers, improve your CV and prepare for interviews.") { sendMessage(it) }
                    "Health" -> ModulePage("Health", "Understand general health information and prepare better questions for qualified professionals.") { sendMessage(it) }
                    "Finance" -> ModulePage("Finance", "Learn about budgeting, saving and financial concepts.") { sendMessage(it) }
                    "Connect" -> ModulePage("Connect", "Communicate, collaborate and organize your ideas.") { sendMessage(it) }
                    "Business" -> ModulePage("Business", "Plan projects, explore markets and develop business ideas.") { sendMessage(it) }
                    "Life" -> ModulePage("Life", "Organize goals, routines and everyday decisions.") { sendMessage(it) }
                    "Humanity" -> ModulePage("Humanity", "Explore ideas that support people, communities and a better future.") { sendMessage(it) }
                    "Future" -> ModulePage("Future", "Explore science, technology and emerging possibilities.") { sendMessage(it) }
                    else -> HomePage(onSelect = { selectedPage = it }, bonusMessages = bonusMessages, rewardedAdsToday = rewardedAdsToday, onRewardEarned = { bonusMessages += MESSAGES_PER_REWARDED_AD; rewardedAdsToday += 1; modelPrefs.edit().putInt("bonus_messages", bonusMessages).putInt("rewarded_ads_today", rewardedAdsToday).apply() })
                }
            }
        }
    }
    }
}

@Composable
private fun AnisLogo(size: Int) {
    // Red app tile with a clean, white six-loop AI knot mark.
    Canvas(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(BrandRed)) {
        val side = this.size.minDimension
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val loopRadius = side * 0.205f
        val orbit = side * 0.145f
        val stroke = side * 0.075f
        for (i in 0 until 6) {
            val angle = i * 60f - 90f
            val radians = angle * PI / 180.0
            val cx = center.x + cos(radians).toFloat() * orbit
            val cy = center.y + sin(radians).toFloat() * orbit
            drawArc(
                color = Color.White,
                startAngle = angle + 35f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(cx - loopRadius, cy - loopRadius),
                size = androidx.compose.ui.geometry.Size(loopRadius * 2f, loopRadius * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun HomePage(
    onSelect: (String) -> Unit,
    bonusMessages: Int,
    rewardedAdsToday: Int,
    onRewardEarned: () -> Unit
) {
    val tools = listOf(
        Triple("Chat", "Instant AI answers", Icons.Default.ChatBubbleOutline),
        Triple("Search", "Find answers on the web", Icons.Default.Search),
        Triple("Deep Research", "Detailed sourced reports", Icons.Default.Insights),
        Triple("Images", "Create AI images", Icons.Default.Image),
        Triple("Files", "Understand your documents", Icons.Default.AttachFile),
        Triple("Voice", "Speak with your AI", Icons.Default.Mic)
    )
    val spaces = listOf(
        Triple("Learn", Icons.Default.School, "Study smarter"),
        Triple("Career", Icons.Default.Work, "Grow your career"),
        Triple("Health", Icons.Default.Favorite, "Wellness guidance"),
        Triple("Finance", Icons.Default.AccountBalance, "Manage money"),
        Triple("Business", Icons.Default.BusinessCenter, "Build ideas"),
        Triple("Life", Icons.Default.AutoAwesome, "Daily goals"),
        Triple("Connect", Icons.Default.Forum, "Communicate"),
        Triple("Humanity", Icons.Default.Public, "Make an impact"),
        Triple("Future", Icons.Default.Explore, "What's next")
    )
    Column(
        Modifier.fillMaxSize().background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFFFFF0F3)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, top = 18.dp, bottom = 18.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("WELCOME TO ANIS ONE", color = BrandRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(9.dp))
                    Text("One app. Many\npossibilities.", color = Ink, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Your AI space for ideas, work and life.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 7.dp))
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { onSelect("Chat") },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text("Start chatting", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(7.dp))
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(shape = RoundedCornerShape(22.dp), color = Color.White, modifier = Modifier.size(104.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.anis_launcher),
                            contentDescription = "ANIS ONE logo",
                            modifier = Modifier.size(88.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        RewardedAdCard(
            bonusMessages = bonusMessages,
            rewardedAdsToday = rewardedAdsToday,
            onRewardEarned = onRewardEarned
        )
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Explore AI tools", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Powerful tools, all in one place", color = Muted, fontSize = 11.sp)
            }
            Text("View all  ›", color = BrandRed, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onSelect("Explore") })
        }
        Spacer(Modifier.height(11.dp))
        tools.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    Surface(
                        modifier = Modifier.weight(1f).height(91.dp).clickable { onSelect(item.first) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                        shadowElevation = 1.dp
                    ) {
                        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(37.dp).background(SoftRed, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                Icon(item.third, contentDescription = null, tint = BrandRed, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.first, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Spacer(Modifier.height(3.dp))
                                Text(item.second, color = Muted, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 2)
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(9.dp))
        }

        Spacer(Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth().clickable { onSelect("Plans") },
            color = SoftRed,
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, contentDescription = null, tint = BrandRed, modifier = Modifier.size(25.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Unlock more with ANIS ONE Pro", color = Ink, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Explore plans and premium benefits", color = Muted, fontSize = 10.sp)
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = BrandRed)
            }
        }

        Spacer(Modifier.height(22.dp))
        Text("Special spaces", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Focused spaces for every part of life", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(11.dp))
        spaces.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    Surface(
                        modifier = Modifier.weight(1f).height(82.dp).padding(bottom = 7.dp).clickable { onSelect(item.first) },
                        color = SoftRed,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.fillMaxSize().padding(vertical = 9.dp, horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(item.second, contentDescription = null, tint = BrandRed, modifier = Modifier.size(21.dp))
                            Spacer(Modifier.height(5.dp))
                            Text(item.first, color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(item.third, color = Muted, fontSize = 8.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        AnisBannerAd()
        Text("One Intelligence. Infinite Possibilities.", color = Muted, fontSize = 10.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
@Composable
private fun RewardedAdCard(
    bonusMessages: Int,
    rewardedAdsToday: Int,
    onRewardEarned: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var rewardedAd by remember { mutableStateOf<RewardedAd?>(null) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Watch a short video to earn 5 extra AI messages.") }
    var reloadKey by remember { mutableIntStateOf(0) }
    val consentReady = adsConsentReady.value

    LaunchedEffect(reloadKey, consentReady) {
        if (!consentReady) {
            status = "Ad privacy choices are being checked. Please wait."
        } else if (rewardedAdsToday < MAX_REWARDED_ADS_PER_DAY && rewardedAd == null && !loading) {
            loading = true
            RewardedAd.load(
                context,
                ANIS_REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        loading = false
                        status = "Ready when you are. Reward is granted after the video completes."
                    }
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        loading = false
                        status = "No video is available right now. Please try again later."
                    }
                }
            )
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = SoftRed,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD5DE))
    ) {
        Column(Modifier.padding(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.OndemandVideo, contentDescription = null, tint = BrandRed)
                Spacer(Modifier.width(8.dp))
                Text("Earn extra AI messages", color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Text("Bonus balance: $bonusMessages messages", color = BrandRedDark, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.padding(top = 7.dp))
            Text("Rewarded videos today: $rewardedAdsToday / $MAX_REWARDED_ADS_PER_DAY", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
            Text(status, color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 7.dp))
            Button(
                onClick = {
                    val ad = rewardedAd
                    if (activity == null) {
                        status = "Unable to open the video on this screen."
                    } else if (rewardedAdsToday >= MAX_REWARDED_ADS_PER_DAY) {
                        status = "You have reached today's rewarded video limit."
                    } else if (ad == null) {
                        status = if (loading) "Video is loading. Please wait a moment." else "No video is ready. Please try again shortly."
                        if (!loading) reloadKey += 1
                    } else {
                        rewardedAd = null
                        ad.fullScreenContentCallback = object : com.google.android.gms.ads.FullScreenContentCallback() {
                            override fun onAdDismissedFullScreenContent() {
                                status = "Thanks for watching. A new video may become available shortly."
                                reloadKey += 1
                            }
                            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                                status = "The video could not be shown. Please try again."
                                reloadKey += 1
                            }
                        }
                        ad.show(activity) {
                            onRewardEarned()
                            status = "Reward added: 5 extra AI messages."
                        }
                    }
                },
                enabled = consentReady && rewardedAdsToday < MAX_REWARDED_ADS_PER_DAY,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(7.dp))
                Text(if (rewardedAdsToday >= MAX_REWARDED_ADS_PER_DAY) "Daily video limit reached" else "Watch video • Get 5 messages")
            }
            Text("Optional. You earn the reward only after the ad provider confirms completion. Never tap ads to earn rewards.", color = Muted, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 7.dp))
        }
    }
}

@Composable
private fun AnisBannerAd() {
    val context = LocalContext.current
    if (!adsConsentReady.value) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Divider(color = Border.copy(alpha = 0.7f), thickness = 1.dp)
        AndroidView(
            factory = { ctx ->
                AdView(ctx).apply {
                    adUnitId = "ca-app-pub-3940256099942544/9214589741"
                    val widthDp = (ctx.resources.displayMetrics.widthPixels /
                        ctx.resources.displayMetrics.density).toInt()
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, widthDp))
                    loadAd(AdRequest.Builder().build())
                }
            },
            modifier = Modifier.fillMaxWidth().wrapContentHeight()
        )
    }
}

@Composable
private fun SectionHeading(kicker: String, title: String) {
    Text(kicker, color = BrandRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Text(title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
}

@Composable
private fun ToolCard(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier = modifier.height(104.dp).clickable { onClick() }, color = Color.White, shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.Center) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
            Spacer(Modifier.height(5.dp))
            Text("Explore  ›", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ExplorePage(onSelect: (String) -> Unit) {
    val pages = listOf(
        Triple("Chat", "Instant AI answers", Icons.Default.ChatBubbleOutline),
        Triple("Web Search", "Find current information", Icons.Default.Search),
        Triple("Deep Research", "Detailed sourced reports", Icons.Default.Insights),
        Triple("News", "Recent stories and updates", Icons.Default.AutoAwesome),
        Triple("Images", "Create AI artwork", Icons.Default.Image),
        Triple("Files", "Understand documents", Icons.Default.AttachFile),
        Triple("Voice", "Speak with your AI", Icons.Default.Mic),
        Triple("Learn", "Lessons and practice", Icons.Default.AutoAwesome),
        Triple("Career", "CV and interview support", Icons.Default.PersonOutline),
        Triple("Health", "General wellness information", Icons.Default.Favorite),
        Triple("Finance", "Budgets and money learning", Icons.Default.Star),
        Triple("Business", "Ideas and planning", Icons.Default.Insights),
        Triple("Connect", "Messages and collaboration", Icons.Default.ChatBubbleOutline),
        Triple("Life", "Goals and daily routines", Icons.Default.CheckCircle),
        Triple("Humanity", "Community and society", Icons.Default.Explore),
        Triple("Future", "Science and emerging trends", Icons.Default.AutoAwesome),
        Triple("Plans", "Explore membership options", Icons.Default.Star)
    )
    Column(Modifier.fillMaxSize().background(Soft).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(18.dp))
        SectionHeading("DISCOVER", "Explore ANIS ONE")
        Text("Everything you need, organised in one place.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        pages.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    Surface(
                        modifier = Modifier.weight(1f).padding(bottom = 10.dp).height(112.dp)
                            .clickable { onSelect(if (item.first == "Web Search") "Search" else item.first) },
                        color = Color.White, shape = RoundedCornerShape(17.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Border), shadowElevation = 1.dp
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.Center) {
                            Box(Modifier.size(36.dp).background(SoftRed, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                Icon(item.third, contentDescription = null, tint = BrandRed, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(item.first, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(item.second, color = Muted, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text("One Intelligence. Infinite Possibilities.", color = Muted, fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun MenuPage(onSelect: (String) -> Unit) {
    val pages = listOf(
        Triple("Home", "Your AI workspace", Icons.Default.Home),
        Triple("Chat", "Start a conversation", Icons.Default.ChatBubbleOutline),
        Triple("Explore", "Discover all tools", Icons.Default.Explore),
        Triple("History", "Recent conversations", Icons.Default.History),
        Triple("Plans", "Membership and benefits", Icons.Default.Star),
        Triple("Profile", "Account and settings", Icons.Default.PersonOutline)
    )
    Column(Modifier.fillMaxSize().background(Soft).verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionHeading("MENU", "Your ANIS ONE")
        Surface(color = Color.White, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Column(Modifier.padding(horizontal = 14.dp)) {
                pages.forEachIndexed { index, item ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(item.first) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).background(SoftRed, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Icon(item.third, contentDescription = null, tint = BrandRed)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(item.first, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(item.second, color = Muted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Muted)
                    }
                    if (index != pages.lastIndex) HorizontalDivider(color = Border)
                }
            }
        }
    }
}

@Composable
private fun ChatPage(lines: List<ChatLine>, busy: Boolean, selectedModel: String, onModelChange: (String) -> Unit, onSuggestion: (String) -> Unit) {
    val context = LocalContext.current
    val reportScope = rememberCoroutineScope()
    var reportTarget by remember { mutableStateOf<String?>(null) }
    var reportReason by remember { mutableStateOf("") }
    var reportSending by remember { mutableStateOf(false) }
    var reportMessage by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }
    DisposableEffect(tts) { onDispose { tts.stop(); tts.shutdown() } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("AI model:", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.width(6.dp))
            listOf("Gemini", "OpenAI").forEach { model ->
                TextButton(onClick = { onModelChange(model) }, colors = ButtonDefaults.textButtonColors(contentColor = if (selectedModel == model) BrandRed else Muted)) {
                    Text(if (selectedModel == model) "✓ $model" else model, fontWeight = if (selectedModel == model) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        if (lines.isEmpty()) {
            Column(Modifier.fillMaxSize().background(Soft).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AnisLogo(58)
                Spacer(Modifier.height(18.dp))
                Text("How can I help you today?", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Ask, explore or create with ANIS ONE.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(22.dp))
                listOf("Explain a difficult topic", "Help me write something", "Research a new idea").forEach { suggestion ->
                    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onSuggestion(suggestion) }, color = Soft, shape = RoundedCornerShape(14.dp)) {
                        Text(suggestion, Modifier.padding(15.dp), color = Ink, fontSize = 13.sp)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                lines.forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                        Surface(color = if (line.fromUser) SoftRed else Color.White, shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = if (line.fromUser) 5.dp else 18.dp, bottomStart = if (line.fromUser) 18.dp else 5.dp), border = if (line.fromUser) null else androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.widthIn(max = 320.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(line.text, color = Ink, lineHeight = 22.sp, fontSize = 14.sp)
                                if (!line.fromUser) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = { if (ttsReady) tts.speak(line.text, TextToSpeech.QUEUE_FLUSH, null, "anis_reply") },
                                            enabled = ttsReady,
                                            contentPadding = PaddingValues(top = 4.dp)
                                        ) {
                                            Icon(Icons.Default.VolumeUp, contentDescription = "Read aloud", modifier = Modifier.size(16.dp), tint = BrandRed)
                                            Spacer(Modifier.width(5.dp))
                                            Text("Read aloud", fontSize = 11.sp, color = BrandRed)
                                        }
                                        TextButton(
                                            onClick = {
                                                reportTarget = line.text
                                                reportReason = ""
                                                reportMessage = ""
                                            },
                                            contentPadding = PaddingValues(top = 4.dp)
                                        ) {
                                            Icon(Icons.Default.Flag, contentDescription = "Report AI response", modifier = Modifier.size(15.dp), tint = BrandRed)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Report", fontSize = 11.sp, color = BrandRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (busy) Text("ANIS ONE is thinking...", color = BrandRed, fontSize = 12.sp)
                if (reportMessage.isNotBlank()) Text(reportMessage, color = if (reportMessage.startsWith("Report sent")) Color(0xFF188038) else BrandRed, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
    if (reportTarget != null) {
        AlertDialog(
            onDismissRequest = { if (!reportSending) reportTarget = null },
            title = { Text("Report AI response") },
            text = {
                Column {
                    Text("Tell us why this response may be harmful, offensive or incorrect.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(reportTarget.orEmpty().take(500), color = Ink, fontSize = 12.sp, maxLines = 5)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { if (it.length <= 500) reportReason = it },
                        label = { Text("Reason (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4
                    )
                    Text("The selected AI response and your optional reason will be sent securely for safety review.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = !reportSending, onClick = {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user == null) {
                        reportMessage = "Please sign in before submitting a report."
                        reportTarget = null
                    } else {
                        reportSending = true
                        reportScope.launch {
                            try {
                                FirebaseFirestore.getInstance().collection("content_reports").add(
                                    mapOf(
                                        "uid" to user.uid,
                                        "content" to reportTarget.orEmpty().take(8000),
                                        "reason" to reportReason.trim(),
                                        "createdAt" to System.currentTimeMillis(),
                                        "status" to "new",
                                        "source" to "ai_response"
                                    )
                                ).await()
                                reportMessage = "Report sent. Thank you for helping keep ANIS ONE safe."
                                reportTarget = null
                            } catch (e: Exception) {
                                reportMessage = "Report could not be sent. Please try again."
                            } finally {
                                reportSending = false
                            }
                        }
                    }
                }) { Text(if (reportSending) "Sending..." else "Submit report", color = BrandRed) }
            },
            dismissButton = {
                TextButton(enabled = !reportSending, onClick = { reportTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun HistoryPage(lines: List<ChatLine>, onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Soft).padding(18.dp)) {
        SectionHeading("YOUR ACTIVITY", "Chat History")
        Text("Pick up where you left off.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        if (lines.isEmpty()) {
            Surface(color = Color.White, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(58.dp).background(SoftRed, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = BrandRed, modifier = Modifier.size(27.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("No conversations yet", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Your recent chat will appear here.", color = Muted, fontSize = 12.sp)
                }
            }
        } else {
            Surface(color = Color.White, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
                Column(Modifier.padding(17.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).background(SoftRed, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = BrandRed)
                        }
                        Column(Modifier.weight(1f).padding(start = 11.dp)) {
                            Text("Current conversation", fontWeight = FontWeight.Bold, color = Ink, fontSize = 14.sp)
                            Text("${lines.size} messages in this session", color = Muted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = BrandRed)
                    }
                    Text(lines.firstOrNull { it.fromUser }?.text.orEmpty().take(120), modifier = Modifier.padding(top = 14.dp), color = Ink, fontSize = 13.sp, lineHeight = 19.sp)
                    Text("OPEN CHAT", color = BrandRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        Text("Recent messages are stored on this device. Sign in from Profile to sync your conversation to your account.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun PlansPage() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionHeading("SIMPLE PRICING", "Choose your plan")
        Text("Preview pricing • Payments are not active yet.", color = Muted, fontSize = 12.sp)
        PlanCard("Free", "$0", "5 AI messages per day", listOf("Basic AI chat", "Ads supported", "Standard access"), false)
        PlanCard("Premium", "$4.99 / month", "100 AI messages per day", listOf("No ads", "Advanced tools", "More daily usage"), true)
        PlanCard("Pro", "$9.99 / month", "300 AI messages per day", listOf("No ads", "Priority access", "Highest daily allowance"), false)
        Text("Subscriptions require Google Play Billing and secure server-side plan validation.", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun PlanCard(name: String, price: String, limit: String, details: List<String>, featured: Boolean) {
    Card(Modifier.fillMaxWidth().padding(vertical = 7.dp), colors = CardDefaults.cardColors(containerColor = if (featured) Color(0xFFFFF1F3) else Soft), border = if (featured) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFC8D1)) else null, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(17.dp)) {
            if (featured) Text("POPULAR", color = BrandRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(price, color = BrandRed, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text(limit, color = Muted, fontSize = 12.sp)
            details.forEach { Text("✓  $it", modifier = Modifier.padding(top = 7.dp), fontSize = 13.sp) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("Coming soon") }
        }
    }
}

@Composable
private fun ProfilePage(lines: MutableList<ChatLine>) {
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var createAccount by remember { mutableStateOf(false) }
    var userEmail by remember { mutableStateOf(auth.currentUser?.email.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var cloudReady by remember { mutableStateOf(false) }
    var apiCheckBusy by remember { mutableStateOf(false) }
    var apiCheckStatus by remember { mutableStateOf("") }

    LaunchedEffect(userEmail) {
        cloudReady = false
        val current = auth.currentUser
        if (userEmail.isNotBlank() && current != null) {
            try {
                val snapshot = db.collection("users").document(current.uid)
                    .collection("chats").document("current").get().await()
                val saved = snapshot.get("messages") as? List<*>
                if (saved != null) {
                    val restored = saved.mapNotNull { item ->
                        val data = item as? Map<*, *> ?: return@mapNotNull null
                        val text = data["text"] as? String ?: return@mapNotNull null
                        ChatLine(text, data["fromUser"] as? Boolean ?: false)
                    }
                    if (restored.isNotEmpty()) {
                        lines.clear()
                        lines.addAll(restored.takeLast(300))
                        status = "Cloud history restored automatically."
                    }
                }
            } catch (e: Exception) {
                status = "Cloud history not available yet. Check Firestore security rules."
            }
        }
        cloudReady = userEmail.isNotBlank() && auth.currentUser != null
    }

    LaunchedEffect(userEmail, lines.size, cloudReady) {
        if (cloudReady && userEmail.isNotBlank() && lines.isNotEmpty()) {
            delay(1500)
            val current = auth.currentUser ?: return@LaunchedEffect
            try {
                val messages = lines.takeLast(300).map { mapOf("text" to it.text, "fromUser" to it.fromUser) }
                db.collection("users").document(current.uid)
                    .collection("chats").document("current")
                    .set(mapOf("messages" to messages, "updatedAt" to System.currentTimeMillis())).await()
            } catch (_: Exception) {
                status = "Automatic cloud sync failed. Check Firestore rules and internet."
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        SectionHeading("ACCOUNT", "Your Profile")
        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://avk0899-oss.github.io/Anis-One/privacy-policy.html"))) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = BrandRed)
            Spacer(Modifier.width(8.dp))
            Text("Read ANIS ONE Privacy Policy", color = BrandRed)
        }
        if (adsPrivacyOptionsRequired.value) {
            TextButton(onClick = {
                val activity = context as? Activity
                if (activity != null) {
                    UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                        status = if (formError == null) "Privacy choices updated." else "Could not open privacy choices: ${formError.message}"
                    }
                } else status = "Privacy settings are unavailable on this screen."
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = BrandRed)
                Spacer(Modifier.width(8.dp))
                Text("Advertising privacy choices", color = BrandRed)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).background(Color(0xFFFFE9ED), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Person, contentDescription = null, tint = BrandRed, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(if (userEmail.isBlank()) "Guest User" else userEmail, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(if (userEmail.isBlank()) "Not signed in" else "Firebase account", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        OutlinedButton(onClick = {
            if (!apiCheckBusy) {
                apiCheckBusy = true
                apiCheckStatus = "Checking API server..."
                scope.launch {
                    try { apiCheckStatus = AnisApi.checkConnection() }
                    catch (e: Exception) { apiCheckStatus = e.message ?: "API connection test failed." }
                    finally { apiCheckBusy = false }
                }
            }
        }, enabled = !apiCheckBusy, modifier = Modifier.fillMaxWidth()) {
            if (apiCheckBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(Icons.Default.CloudDone, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (apiCheckBusy) "Testing API..." else "Test AI server connection")
        }
        if (apiCheckStatus.isNotBlank()) Text(
            apiCheckStatus,
            color = if (apiCheckStatus.startsWith("Server online")) Color(0xFF188038) else BrandRed,
            fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
        )
        if (userEmail.isBlank()) {
            Text(if (createAccount) "Create your account" else "Sign in to ANIS ONE", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password (6+ characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(10.dp))
            Button(onClick = {
                if (email.isBlank() || password.length < 6 || busy) {
                    status = "Enter a valid email and a password with at least 6 characters."
                } else {
                    busy = true
                    status = ""
                    scope.launch {
                        try {
                            val result = if (createAccount) auth.createUserWithEmailAndPassword(email.trim(), password).await()
                                else auth.signInWithEmailAndPassword(email.trim(), password).await()
                            userEmail = result.user?.email.orEmpty()
                            status = "Signed in successfully."
                        } catch (e: Exception) {
                            status = e.message ?: "Authentication failed. Check Firebase Email/Password sign-in is enabled."
                        } finally { busy = false }
                    }
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) {
                Text(if (busy) "Please wait..." else if (createAccount) "Create account" else "Sign in")
            }
            TextButton(onClick = { createAccount = !createAccount; status = "" }, modifier = Modifier.fillMaxWidth()) {
                Text(if (createAccount) "Already have an account? Sign in" else "New here? Create account", color = BrandRed)
            }
        } else {
            Button(onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    try {
                        val messages = lines.takeLast(300).map { mapOf("text" to it.text, "fromUser" to it.fromUser) }
                        db.collection("users").document(auth.currentUser!!.uid)
                            .collection("chats").document("current")
                            .set(mapOf("messages" to messages, "updatedAt" to System.currentTimeMillis())).await()
                        status = "Chat history saved securely to your account."
                    } catch (e: Exception) {
                        status = e.message ?: "Could not save cloud history. Create the Firestore database first."
                    } finally { busy = false }
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) {
                Text(if (busy) "Syncing..." else "Save chat history to cloud")
            }
            OutlinedButton(onClick = {
                if (busy) return@OutlinedButton
                busy = true
                scope.launch {
                    try {
                        val snapshot = db.collection("users").document(auth.currentUser!!.uid)
                            .collection("chats").document("current").get().await()
                        val messages = snapshot.get("messages") as? List<*>
                        if (messages != null) {
                            val restored = messages.mapNotNull { item ->
                                val data = item as? Map<*, *> ?: return@mapNotNull null
                                val text = data["text"] as? String ?: return@mapNotNull null
                                ChatLine(text, data["fromUser"] as? Boolean ?: false)
                            }
                            lines.clear()
                            lines.addAll(restored.takeLast(300))
                            status = "Cloud history restored."
                        } else status = "No cloud history found for this account."
                    } catch (e: Exception) {
                        status = e.message ?: "Could not restore cloud history."
                    } finally { busy = false }
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Restore cloud history") }
            OutlinedButton(onClick = {
                auth.signOut()
                userEmail = ""
                status = "Signed out."
            }, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { showDeleteConfirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandRed)) {
                Icon(Icons.Default.DeleteForever, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Delete account and cloud data")
            }
        }
        if (status.isNotBlank()) Text(status, color = if (status.contains("success", true) || status.contains("saved", true) || status.contains("restored", true)) Color(0xFF188038) else BrandRed, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(16.dp))
        listOf("Language", "Notifications", "Privacy & Security", "Help & Support", "About ANIS ONE").forEach {
            Text(it, Modifier.fillMaxWidth().padding(vertical = 14.dp), color = Ink)
            HorizontalDivider(color = Border)
        }
        Text("Cloud history is private to the signed-in account. Account deletion removes the ANIS ONE Firebase account and the app's current cloud chat record. Google and other providers may retain data under their own policies.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busy) showDeleteConfirm = false },
            title = { Text("Delete ANIS ONE account?") },
            text = { Text("This permanently deletes your Firebase account and ANIS ONE cloud chat record. This action cannot be undone. You may need to sign in again recently before deletion can complete.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val current = auth.currentUser
                    if (current == null) {
                        showDeleteConfirm = false
                        userEmail = ""
                        status = "You are already signed out."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                val uid = current.uid
                                db.collection("users").document(uid).collection("chats").document("current").delete().await()
                                val reportSnapshot = db.collection("content_reports").whereEqualTo("uid", uid).get().await()
                                if (!reportSnapshot.isEmpty) {
                                    reportSnapshot.documents.chunked(450).forEach { reportChunk ->
                                        val reportBatch = db.batch()
                                        reportChunk.forEach { reportBatch.delete(it.reference) }
                                        reportBatch.commit().await()
                                    }
                                }
                                db.collection("users").document(uid).delete().await()
                                current.delete().await()
                                lines.clear()
                                context.getSharedPreferences("anis_one", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                                userEmail = ""
                                password = ""
                                status = "Your ANIS ONE account and app cloud chat record were deleted."
                            } catch (e: Exception) {
                                status = "Account deletion could not finish. Please sign in again and retry. ${e.message ?: ""}"
                            } finally {
                                busy = false
                                showDeleteConfirm = false
                            }
                        }
                    }
                }) { Text(if (busy) "Deleting..." else "Delete permanently", color = BrandRed) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AdminPage() {
    val auth = remember { FirebaseAuth.getInstance() }
    var isAdmin by remember { mutableStateOf<Boolean?>(null) }
    var message by remember { mutableStateOf("Checking secure administrator access...") }
    LaunchedEffect(auth.currentUser?.uid) {
        val user = auth.currentUser
        if (user == null) {
            isAdmin = false
            message = "Sign in with an authorized administrator account."
        } else {
            try {
                val token = user.getIdToken(true).await()
                isAdmin = token.claims["admin"] == true
                message = if (isAdmin == true) "Administrator access verified." else "Access denied. This account has no server-assigned admin role."
            } catch (e: Exception) {
                isAdmin = false
                message = "Could not verify administrator role. Please try again."
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        SectionHeading("RESTRICTED AREA", "Admin Dashboard")
        Text(message, color = if (isAdmin == true) Color(0xFF188038) else BrandRed, fontSize = 13.sp, lineHeight = 20.sp)
        if (isAdmin == true) {
            Text("Administrator identity confirmed. Sensitive user data and account actions must remain on authenticated server-side admin endpoints.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
        } else {
            Text("Admin access stays locked until a trusted backend assigns the Firebase custom claim admin = true. Never put an admin password or secret inside this app.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
        }
    }
}

@Composable
private fun InfoPage(title: String, description: String, items: List<String>, status: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        SectionHeading("ANIS ONE TOOL", title)
        Text(description, color = Muted, lineHeight = 22.sp, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        items.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), color = Soft, shape = RoundedCornerShape(14.dp)) {
                Text(item, Modifier.padding(16.dp), color = Ink, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(color = Color(0xFFFFF1F3), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text("DEMO PREVIEW  •  $status", Modifier.padding(13.dp), color = BrandRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VoicePage(onStart: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Soft).padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(color = Color.White, shape = RoundedCornerShape(26.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), shadowElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(92.dp).background(SoftRed, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = BrandRed, modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text("Voice Assistant", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Talk naturally with ANIS ONE. Speak your question in chat and listen to the answer.", color = Muted, fontSize = 13.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(20.dp))
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Mic, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Open voice chat")
                }
                Text("Microphone access depends on your Android speech-recognition service.", color = Muted, fontSize = 10.sp, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun ModulePage(title: String, description: String, onAsk: (String) -> Unit) {
    var question by remember(title) { mutableStateOf("") }
    var one by remember(title) { mutableStateOf("") }
    var two by remember(title) { mutableStateOf("") }
    var three by remember(title) { mutableStateOf("") }
    var result by remember(title) { mutableStateOf("") }
    val checks = remember(title) { androidx.compose.runtime.mutableStateListOf(false, false, false, false) }
    val prompts = when (title) {
        "Learn" -> listOf("Teach me a topic step by step", "Make a 7-day study plan", "Create a quiz and check my answers")
        "Career" -> listOf("Improve my CV for a job", "Prepare me for an interview", "Make a job-search plan")
        "Health" -> listOf("Explain a health topic", "Suggest balanced meal ideas", "Prepare questions for my doctor")
        "Finance" -> listOf("Build an emergency fund plan", "Explain compound interest", "Make a debt repayment plan")
        "Connect" -> listOf("Draft a professional message", "Create a meeting agenda", "Help resolve a communication issue")
        "Business" -> listOf("Validate my business idea", "Build a marketing plan", "Estimate startup risks")
        "Life" -> listOf("Build a daily routine", "Break my goals into weekly steps", "Create a habit plan")
        "Humanity" -> listOf("Suggest a community project", "Compare solutions to a social problem", "Explore sustainable living")
        else -> listOf("Explain an emerging technology", "Explore future career trends", "Compare future scenarios")
    }
    val guidance = when (title) {
        "Learn" -> "Act as a patient tutor. Explain in steps, use examples, adapt to my level and finish with a practice question."
        "Career" -> "Act as a practical career coach. Never invent qualifications or vacancies; warn about recruitment scams and fees."
        "Health" -> "Give general evidence-informed health education, not diagnosis or treatment. Do not prescribe medicines or dosages. Mention warning signs and urgent care when appropriate."
        "Finance" -> "Give financial education and budgeting help, not personalized investment, tax or legal advice. State assumptions, show calculations and explain risks. Never guarantee returns."
        "Connect" -> "Be a respectful communication assistant. Provide clear ready-to-use drafts, agendas and action lists."
        "Business" -> "Be a careful small-business planning assistant. Cover customers, problem, offer, validation, costs, risks and next steps. Label estimates."
        "Life" -> "Be a supportive planning assistant. Turn goals into realistic manageable actions without judgment."
        "Humanity" -> "Give balanced, inclusive, evidence-aware explanations and constructive community solutions."
        else -> "Explore science, technology and future scenarios. Separate established evidence, plausible forecasts and speculation; explain uncertainty."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionHeading("SPECIAL SPACE", title)
        Text(description, color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(14.dp))
        when (title) {
            "Finance" -> {
                Text("MONTHLY BUDGET CALCULATOR", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(one, { one = it; result = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Monthly income") }, singleLine = true)
                OutlinedTextField(two, { two = it; result = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Monthly expenses") }, singleLine = true)
                Button(onClick = {
                    val income = one.toDoubleOrNull()
                    val expenses = two.toDoubleOrNull()
                    result = if (income == null || expenses == null || income < 0 || expenses < 0) "Enter valid non-negative numbers."
                    else "Monthly balance: " + String.format("%.2f", income - expenses) + "\nSavings rate: " + if (income > 0) String.format("%.1f", ((income - expenses) / income) * 100) + "%" else "N/A"
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Calculate my balance") }
            }
            "Career" -> ProfessionalCvBuilder(onAsk = onAsk)
            "Life", "Health" -> {
                Text(if (title == "Life") "DAILY HABIT TRACKER" else "WELLNESS CHECKLIST", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                val items = if (title == "Life") listOf("Drink enough water", "Move or exercise", "Read or learn for 20 minutes", "Plan tomorrow") else listOf("Had water regularly", "Included balanced food", "Got some movement", "Made time to rest")
                items.forEachIndexed { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checks[index], onCheckedChange = { checks[index] = it })
                        Text(item, color = Ink, fontSize = 13.sp)
                    }
                }
                Text(checks.count { it }.toString() + " of 4 items completed", color = BrandRed, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                TextButton(onClick = { for (i in checks.indices) checks[i] = false }) { Text("Reset checklist") }
                if (title == "Health") Text("This is general wellness support, not a medical assessment. For urgent symptoms, contact local emergency services.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
            "Business" -> {
                Text("STARTUP COST ESTIMATOR", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(one, { one = it; result = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("One-time setup cost") }, singleLine = true)
                OutlinedTextField(two, { two = it; result = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Monthly running cost") }, singleLine = true)
                OutlinedTextField(three, { three = it; result = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Expected monthly revenue") }, singleLine = true)
                Button(onClick = {
                    val setup = one.toDoubleOrNull(); val cost = two.toDoubleOrNull(); val revenue = three.toDoubleOrNull()
                    result = if (setup == null || cost == null || revenue == null || setup < 0 || cost < 0 || revenue < 0) "Enter valid non-negative numbers in all fields."
                    else "Monthly operating result: " + String.format("%.2f", revenue - cost) + "\nFirst-month cash after setup: " + String.format("%.2f", revenue - cost - setup) + "\nEstimates only; results are not guaranteed."
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Estimate business costs") }
            }
            "Learn" -> Text("Choose a topic below for a lesson, examples and a practice quiz.", color = Muted, fontSize = 12.sp)
            "Connect" -> {
                Text("MESSAGE DRAFTING", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(one, { one = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Who is the message for?") }, singleLine = true)
                OutlinedTextField(two, { two = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("What do you want to say?") }, minLines = 3)
                Button(onClick = { onAsk(guidance + " Draft a clear message for " + one + ". Main points: " + two + ". Give a polished and a shorter version.") }, enabled = one.isNotBlank() && two.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Draft my message") }
            }
            "Humanity", "Future" -> {
                OutlinedTextField(one, { one = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(if (title == "Humanity") "Community issue to improve" else "Technology or trend to explore") }, minLines = 2)
                Button(onClick = { onAsk(guidance + " Create a structured, practical plan or analysis for: " + one + ". Include steps, opportunities, risks and uncertainties.") }, enabled = one.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text(if (title == "Humanity") "Create community action plan" else "Explore future scenarios") }
            }
        }
        if (result.isNotBlank()) Surface(Modifier.fillMaxWidth().padding(top = 10.dp), color = Color(0xFFFFF1F3), shape = RoundedCornerShape(12.dp)) {
            Text(result, Modifier.padding(14.dp), color = Ink, fontSize = 13.sp, lineHeight = 20.sp)
        }
        Spacer(Modifier.height(18.dp))
        Text("ASK THE AI ASSISTANT", color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
        OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text("Type your question or goal...") }, minLines = 3, maxLines = 5, shape = RoundedCornerShape(14.dp))
        Button(onClick = { if (question.isNotBlank()) onAsk("ANIS ONE " + title + " assistant. " + guidance + "\n\nUser request: " + question.trim() + "\n\nGive a useful structured answer with practical next steps.") }, enabled = question.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 10.dp), colors = ButtonDefaults.buttonColors(containerColor = BrandRed), shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Ask " + title + " assistant")
        }
        Spacer(Modifier.height(18.dp))
        Text("QUICK START", color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
        prompts.forEach { prompt ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onAsk("ANIS ONE " + title + " assistant. " + guidance + "\n\nUser request: " + prompt + "\n\nGive a useful structured answer with practical next steps.") }, color = Soft, shape = RoundedCornerShape(13.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(prompt, Modifier.weight(1f), fontSize = 13.sp, color = Ink)
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = BrandRed)
                }
            }
        }
        if (title == "Finance") Text("Financial information is educational, not personalized investment, tax or legal advice.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 14.dp))
    }
}


@Composable
private fun ProfessionalCvBuilder(onAsk: (String) -> Unit) {
    val context = LocalContext.current
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var targetRole by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var skills by remember { mutableStateOf("") }
    var experience by remember { mutableStateOf("") }
    var education by remember { mutableStateOf("") }
    var certifications by remember { mutableStateOf("") }
    var languages by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    writeProfessionalCvPdf(output, fullName, email, phone, location, targetRole, summary, skills, experience, education, certifications, languages)
                } ?: throw IllegalStateException("Could not open the selected save location.")
                status = "Your professional CV PDF has been saved."
            } catch (e: Exception) {
                status = "PDF could not be saved: " + (e.message ?: "Please try again.")
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Text("PROFESSIONAL CV BUILDER", color = BrandRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("Fill in your real details. Required facts are never invented. Your PDF is created on your phone.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp, bottom = 10.dp))
        Text("PERSONAL DETAILS", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(fullName, { fullName = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Full name *") }, singleLine = true)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Professional email") }, singleLine = true)
        OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Phone / WhatsApp") }, singleLine = true)
        OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("City, country") }, singleLine = true)
        Text("CAREER PROFILE", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        OutlinedTextField(targetRole, { targetRole = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Target job title *") }, singleLine = true)
        OutlinedTextField(summary, { summary = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Professional summary") }, minLines = 3)
        OutlinedTextField(skills, { skills = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Key skills (comma separated)") }, minLines = 2)
        Text("WORK & EDUCATION", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        OutlinedTextField(experience, { experience = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Work experience (job, employer, dates, duties)") }, minLines = 4)
        OutlinedTextField(education, { education = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Education (qualification, institute, year)") }, minLines = 3)
        OutlinedTextField(certifications, { certifications = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Certificates / training (optional)") }, minLines = 2)
        OutlinedTextField(languages, { languages = it }, Modifier.fillMaxWidth().padding(top = 7.dp), label = { Text("Languages and proficiency") }, minLines = 2)
        Button(
            onClick = {
                val cv = """Create a polished, ATS-friendly CV using ONLY these supplied facts. Do not invent dates, employers, qualifications, achievements, skills or language levels. If information is missing, omit it or mark it for the user to complete. Use concise professional wording, clear section headings and job-targeted keywords. Suggest improvements separately from factual CV content.
Name: $fullName
Email: $email
Phone: $phone
Location: $location
Target role: $targetRole
Summary: $summary
Skills: $skills
Experience: $experience
Education: $education
Certificates: $certifications
Languages: $languages
Return a complete CV draft and a short list of missing details to improve it."""
                onAsk("Act as a senior CV writer and ATS resume specialist. " + cv)
            },
            enabled = fullName.isNotBlank() && targetRole.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandRed)
        ) { Text("Improve CV with AI") }
        OutlinedButton(
            onClick = { pdfLauncher.launch((fullName.ifBlank { "Professional" }.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")) + "_CV.pdf") },
            enabled = fullName.isNotBlank() && targetRole.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) { Icon(Icons.Default.PictureAsPdf, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Create and save CV as PDF") }
        if (status.isNotBlank()) Text(status, color = BrandRed, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        Text("Tip: Add measurable achievements, exact employment dates and relevant certificates where available. Review every detail before applying.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

private fun writeProfessionalCvPdf(
    output: OutputStream, name: String, email: String, phone: String, location: String,
    role: String, summary: String, skills: String, experience: String, education: String,
    certifications: String, languages: String
) {
    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 44f
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(45, 49, 57); textSize = 10.5f; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(227, 24, 55); textSize = 12f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(30, 34, 42); textSize = 24f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    val rolePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(227, 24, 55); textSize = 12f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(100, 105, 115); textSize = 9f }
    var pageNumber = 0
    var page: PdfDocument.Page? = null
    var canvas: android.graphics.Canvas? = null
    var y = 0f
    fun newPage() {
        page?.let { document.finishPage(it) }
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page!!.canvas
        canvas!!.drawColor(android.graphics.Color.WHITE)
        y = 48f
        if (pageNumber > 1) {
            canvas!!.drawText(name, margin, y, heading)
            y += 24f
        }
    }
    fun ensure(height: Float) { if (y + height > pageHeight - 48f) newPage() }
    fun wrapped(text: String, paint: Paint, indent: Float = 0f) {
        val maxWidth = pageWidth - margin * 2 - indent
        var line = ""
        text.split(Regex("\\s+")).forEach { word ->
            if (word.isBlank()) return@forEach
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                ensure(15f); canvas!!.drawText(line, margin + indent, y, paint); y += 14f; line = word
            } else line = candidate
        }
        if (line.isNotEmpty()) { ensure(15f); canvas!!.drawText(line, margin + indent, y, paint); y += 14f }
    }
    fun section(label: String, value: String) {
        if (value.isBlank()) return
        ensure(34f)
        y += 9f
        canvas!!.drawText(label.uppercase(), margin, y, heading)
        y += 17f
        value.lines().forEach { line -> if (line.isNotBlank()) wrapped(line.trim(), body) }
    }
    try {
        newPage()
        canvas!!.drawText(name.trim(), margin, y + 4f, namePaint); y += 27f
        canvas!!.drawText(role.trim(), margin, y, rolePaint); y += 17f
        val contact = listOf(email, phone, location).filter { it.isNotBlank() }.joinToString("   |   ")
        if (contact.isNotBlank()) { wrapped(contact, small); y += 2f }
        canvas!!.drawLine(margin, y + 2f, pageWidth - margin, y + 2f, Paint().apply { color = android.graphics.Color.LTGRAY; strokeWidth = 1f })
        y += 12f
        section("Professional Summary", summary)
        section("Core Skills", skills)
        section("Work Experience", experience)
        section("Education", education)
        section("Certifications & Training", certifications)
        section("Languages", languages)
        ensure(24f)
        y += 12f
        canvas!!.drawText("Prepared with ANIS ONE • Please verify all details before submission.", margin, y, small)
        document.finishPage(page!!)
        document.writeTo(output)
    } finally { document.close() }
}

@Composable
private fun ToolQueryPage(title: String, action: String, description: String) {
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<AnisResult?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionHeading("ANIS ONE TOOL", title)
        Text(description, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(16.dp))
        BasicTextField(value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().background(Soft, RoundedCornerShape(16.dp)).padding(15.dp),
            minLines = 3, maxLines = 6,
            decorationBox = { inner -> if (query.isEmpty()) Text("What would you like to find out?", color = Muted, fontSize = 14.sp); inner() })
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            val prompt = query.trim()
            if (prompt.isNotEmpty() && !busy) {
                busy = true; result = null; error = ""
                scope.launch {
                    try {
                        result = when (action) {
                            "research" -> AnisApi.deepResearch(prompt)
                            "news" -> AnisApi.news(prompt)
                            else -> AnisApi.webSearch(prompt)
                        }
                    } catch (e: Exception) { error = e.message ?: "Service is not available yet." }
                    finally { busy = false }
                }
            }
        }, enabled = query.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = BrandRed), shape = RoundedCornerShape(12.dp)) {
            if (busy) { CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
            Text(if (busy) "Working..." else if (action == "research") "Start research" else "Search web")
        }
        if (error.isNotBlank()) Text(error, color = BrandRed, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        result?.let { data ->
            Spacer(Modifier.height(18.dp))
            Text("RESULT", color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
            if (data.text.isNotBlank()) Surface(color = Soft, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text(data.text, Modifier.padding(15.dp), color = Ink, fontSize = 13.sp, lineHeight = 20.sp)
            }
            if (data.sources.isNotEmpty()) {
                Text("SOURCES", color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                data.sources.forEachIndexed { index, source ->
                    Surface(color = Color.White, shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                            try { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(source.second))) } catch (_: Exception) { }
                        }) {
                        Column(Modifier.padding(13.dp)) {
                            Text("${index + 1}. ${source.first}", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(source.second, color = BrandRed, fontSize = 10.sp, maxLines = 2)
                        }
                    }
                }
            }
            if (data.text.isBlank() && data.sources.isEmpty()) Text("No results were returned. Try another query.", color = Muted, fontSize = 12.sp)
        }
        Text("Search and research need the configured Cloudflare API services.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 18.dp))
    }
}

@Composable
private fun ImageStudioPage() {
    var prompt by remember { mutableStateOf("") }
    var imageData by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showImageReport by remember { mutableStateOf(false) }
    var imageReportReason by remember { mutableStateOf("") }
    var imageReportSending by remember { mutableStateOf(false) }
    var imageReportStatus by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionHeading("CREATE", "AI Image Studio")
        Text("Create images for free with Cloudflare AI. Daily usage limits apply.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        BasicTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth().background(Soft, RoundedCornerShape(15.dp)).padding(15.dp), minLines = 3, maxLines = 6, decorationBox = { inner -> if (prompt.isEmpty()) Text("A cinematic mountain landscape at sunrise...", color = Muted); inner() })
        Spacer(Modifier.height(12.dp))
        Button(onClick = { if (prompt.isNotBlank() && !busy) { busy = true; error = ""; imageData = ""; imageReportStatus = ""; scope.launch { try { imageData = AnisApi.generateImage(prompt.trim()) } catch (e: Exception) { error = e.message ?: "Image generation failed." } finally { busy = false } } } }, enabled = prompt.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(if (busy) "Creating image..." else "Generate image")
        }
        if (error.isNotBlank()) Text(error, color = BrandRed, modifier = Modifier.padding(top = 12.dp), fontSize = 12.sp)
        if (imageData.isNotBlank()) {
            val bytes = remember(imageData) { Base64.decode(imageData, Base64.DEFAULT) }
            val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = "Generated image", modifier = Modifier.fillMaxWidth().padding(top = 16.dp), contentScale = ContentScale.Fit)
                OutlinedButton(onClick = { imageReportReason = ""; showImageReport = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Icon(Icons.Default.Flag, contentDescription = null, tint = BrandRed)
                    Spacer(Modifier.width(6.dp))
                    Text("Report this image", color = BrandRed)
                }
            }
        }
        if (imageReportStatus.isNotBlank()) Text(imageReportStatus, color = if (imageReportStatus.startsWith("Report sent")) Color(0xFF188038) else BrandRed, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Text("Image generation may use paid API credits.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 12.dp))
    }
    if (showImageReport) {
        AlertDialog(
            onDismissRequest = { if (!imageReportSending) showImageReport = false },
            title = { Text("Report generated image") },
            text = {
                Column {
                    Text("Tell us why this AI-generated image may be harmful, offensive or misleading.", color = Muted, fontSize = 13.sp)
                    Text("Prompt: ${prompt.take(350)}", color = Ink, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    OutlinedTextField(value = imageReportReason, onValueChange = { if (it.length <= 500) imageReportReason = it }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4)
                    Text("The image prompt and your optional reason will be sent for safety review.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = !imageReportSending, onClick = {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user == null) {
                        imageReportStatus = "Please sign in before submitting a report."
                        showImageReport = false
                    } else {
                        imageReportSending = true
                        scope.launch {
                            try {
                                FirebaseFirestore.getInstance().collection("content_reports").add(
                                    mapOf(
                                        "uid" to user.uid,
                                        "content" to "AI image prompt: ${prompt.trim()}".take(8000),
                                        "reason" to imageReportReason.trim(),
                                        "createdAt" to System.currentTimeMillis(),
                                        "status" to "new",
                                        "source" to "ai_image"
                                    )
                                ).await()
                                imageReportStatus = "Report sent. Thank you for helping keep ANIS ONE safe."
                                showImageReport = false
                            } catch (e: Exception) {
                                imageReportStatus = "Report could not be sent. Please try again."
                            } finally {
                                imageReportSending = false
                            }
                        }
                    }
                }) { Text(if (imageReportSending) "Sending..." else "Submit report", color = BrandRed) }
            },
            dismissButton = { TextButton(enabled = !imageReportSending, onClick = { showImageReport = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FileLibraryPage(onUseText: (String) -> Unit) {
    val context = LocalContext.current
    var fileName by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Choose a text, JSON, XML, PDF or DOCX file to analyze it with ANIS ONE.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected document"
                val mime = context.contentResolver.getType(uri).orEmpty()
                val stream = context.contentResolver.openInputStream(uri)
                preview = when {
                    mime == "application/pdf" -> {
                        PDFBoxResourceLoader.init(context)
                        stream?.use { input -> PDDocument.load(input).use { document -> PDFTextStripper().getText(document) } }.orEmpty().take(20000)
                    }
                    mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                        stream?.use { input -> ZipInputStream(input).use { zip ->
                            var entry = zip.nextEntry
                            var extracted = ""
                            while (entry != null) {
                                if (entry.name == "word/document.xml") {
                                    val xml = zip.readBytes().toString(Charsets.UTF_8)
                                    extracted = xml.replace(Regex("</w:p>"), " ").replace(Regex("<[^>]+>"), "")
                                        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                                    break
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                            extracted
                        } }.orEmpty().take(20000)
                    }
                    mime.startsWith("text/") || mime in listOf("application/json", "application/xml") -> stream?.bufferedReader()?.use { it.readText() }?.take(20000).orEmpty()
                    else -> ""
                }
                message = if (preview.isBlank()) "No readable text found. The PDF may be scanned or the file may be empty." else "File ready. Review the preview, then send it to ANIS ONE."
            } catch (e: Exception) {
                preview = ""
                message = "Could not read this file: " + (e.message ?: "unknown error")
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        SectionHeading("DOCUMENT TOOLS", "File Library")
        Text("Select a TXT, CSV, JSON, XML, PDF or DOCX document and ask ANIS ONE to summarize, explain or analyze it.", color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { picker.launch(arrayOf("text/*", "application/json", "application/xml", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) {
            Icon(Icons.Default.UploadFile, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Choose a document")
        }
        if (fileName.isNotBlank()) Text(fileName, modifier = Modifier.padding(top = 14.dp), fontWeight = FontWeight.SemiBold, color = Ink)
        Text(message, modifier = Modifier.padding(top = 10.dp), color = Muted, fontSize = 12.sp)
        if (preview.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Surface(color = Soft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Text(preview.take(5000), Modifier.padding(14.dp), color = Ink, fontSize = 12.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { onUseText(preview) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) {
                Text("Analyze with ANIS ONE")
            }
            Text("The first 20,000 characters are sent to the AI service. Avoid selecting confidential documents.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}