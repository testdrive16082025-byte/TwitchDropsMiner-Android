package com.tdm.android

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.tdm.android.data.AuthStorage
import com.tdm.android.data.CampaignFilter
import com.tdm.android.data.DropBenefitUi
import com.tdm.android.data.DropCampaignUi
import com.tdm.android.data.LiveStreamCandidate
import com.tdm.android.data.MinerUiState
import com.tdm.android.data.PriorityMode
import com.tdm.android.data.TimedDropUi
import com.tdm.android.data.TwitchSession
import com.tdm.android.miner.MinerForegroundService
import com.tdm.android.miner.MinerRepository
import com.tdm.android.network.InvalidTwitchTokenException
import com.tdm.android.network.TwitchAuthApi
import com.tdm.android.ui.TwitchLoginScreen
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        MinerRepository.initPreferences(applicationContext)
        setContent {
            TwitchMinerTheme {
                AppRoot()
            }
        }
    }
}

private val TwitchPurple = Color(0xFF9146FF)
private val TwitchPurpleLight = Color(0xFFBF94FF)
private val TwitchPurpleDeep = Color(0xFF6D28D9)
private val ObsidianBg = Color(0xFF150B27)
private val GlassSurface = Color(0x881B1230)
private val GlassSurfaceStrong = Color(0xCC160F26)
private val EmeraldLive = Color(0xFF00E676)

@Composable
fun TwitchMinerTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = TwitchPurple,
        secondary = TwitchPurpleLight,
        background = ObsidianBg,
        surface = Color(0xFF1A102E),
        onPrimary = Color.White,
        onBackground = Color(0xFFEFEFF1),
        onSurface = Color(0xFFEFEFF1)
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun AmbientBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF21113D),
                        Color(0xFF170D2B),
                        Color(0xFF150B27),
                        Color(0xFF1F103A)
                    )
                )
            )

            val glowRadius = size.width * 0.95f
            val topCenter = Offset(size.width * 0.5f, size.height * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        TwitchPurple.copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = topCenter,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = topCenter
            )

            val bottomCenter = Offset(size.width * 0.5f, size.height * 0.88f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        TwitchPurple.copy(alpha = 0.20f),
                        Color.Transparent
                    ),
                    center = bottomCenter,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = bottomCenter
            )
        }
        content()
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    containerColor: Color = GlassSurface,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = if (borderColor != null) {
        BorderStroke(1.dp, borderColor)
    } else {
        BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.18f),
                    Color.White.copy(alpha = 0.05f)
                )
            )
        )
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius),
        border = border,
        modifier = modifier
    ) {
        Column(content = content)
    }
}

@Composable
private fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    fillColors: List<Color> = listOf(Color(0xFF00E676), Color(0xFF00BFA5))
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(fillColors))
            )
        }
    }
}

@Composable
private fun TwitchGlitchBadge(
    size: Dp = 38.dp,
    cornerRadius: Dp = 12.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    listOf(TwitchPurple, TwitchPurpleDeep)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        TwitchGlitchVector(
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

@Composable
private fun TwitchGlitchVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 28f

        val outer = Path().apply {
            moveTo(5f * sx, 0f)
            lineTo(0f, 5f * sy)
            lineTo(0f, 23f * sy)
            lineTo(6f * sx, 23f * sy)
            lineTo(6f * sx, 28f * sy)
            lineTo(11f * sx, 23f * sy)
            lineTo(15f * sx, 23f * sy)
            lineTo(24f * sx, 14f * sy)
            lineTo(24f * sx, 0f)
            close()
        }
        drawPath(outer, color = Color(0xFF0E0E10))

        val face = Path().apply {
            moveTo(22f * sx, 13f * sy)
            lineTo(18f * sx, 17f * sy)
            lineTo(14f * sx, 17f * sy)
            lineTo(10.5f * sx, 20.5f * sy)
            lineTo(10.5f * sx, 17f * sy)
            lineTo(6f * sx, 17f * sy)
            lineTo(6f * sx, 2f * sy)
            lineTo(22f * sx, 2f * sy)
            close()
        }
        drawPath(face, color = Color.White)

        drawRect(
            color = Color(0xFF0E0E10),
            topLeft = Offset(11.5f * sx, 6f * sy),
            size = Size(2f * sx, 6f * sy)
        )
        drawRect(
            color = Color(0xFF0E0E10),
            topLeft = Offset(17f * sx, 6f * sy),
            size = Size(2f * sx, 6f * sy)
        )
    }
}

private sealed interface AuthUiState {
    data object Checking : AuthUiState
    data object LoggedOut : AuthUiState
    data object LoggingInWebView : AuthUiState
    data object Validating : AuthUiState
    data class LoggedIn(val session: TwitchSession) : AuthUiState
}

private fun formatMinutesAsClock(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return String.format(Locale.US, "%d:%02d:00", h, m)
}

private fun formatDate(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(epochMs))
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val authStorage = remember { AuthStorage(context) }
    val scope = rememberCoroutineScope()

    var uiState by remember { mutableStateOf<AuthUiState>(AuthUiState.Checking) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }

    fun verifyAndSaveToken(token: String) {
        scope.launch {
            uiState = AuthUiState.Validating
            errorMessage = null
            TwitchAuthApi.validateToken(token)
                .onSuccess { session ->
                    authStorage.saveSession(session)
                    authStorage.getOrCreateDeviceId()
                    uiState = AuthUiState.LoggedIn(session)
                }
                .onFailure { err ->
                    if (err is InvalidTwitchTokenException) {
                        authStorage.clearSession()
                    }
                    errorMessage = err.message ?: "Не удалось проверить токен"
                    uiState = AuthUiState.LoggedOut
                }
        }
    }

    LaunchedEffect(Unit) {
        val savedSession = authStorage.getSavedSession()
        val savedToken = savedSession?.accessToken ?: authStorage.getAccessToken()
        if (savedToken.isNullOrBlank()) {
            uiState = AuthUiState.LoggedOut
        } else {
            TwitchAuthApi.validateToken(savedToken)
                .onSuccess { session ->
                    authStorage.saveSession(session)
                    uiState = AuthUiState.LoggedIn(session)
                }
                .onFailure { err ->
                    if (err is InvalidTwitchTokenException) {
                        authStorage.clearSession()
                        errorMessage = "Сохранённая сессия истекла, войдите снова."
                        uiState = AuthUiState.LoggedOut
                    } else if (savedSession != null) {
                        MinerRepository.addLog("Нет интернета — вход по сохранённой сессии (${savedSession.login}).")
                        errorMessage = null
                        uiState = AuthUiState.LoggedIn(savedSession)
                    } else {
                        errorMessage = "Нет подключения к интернету. Проверьте сеть и повторите вход."
                        uiState = AuthUiState.LoggedOut
                    }
                }
        }
    }

    if (uiState == AuthUiState.LoggingInWebView) {
        TwitchLoginScreen(
            onTokenCaptured = { token -> verifyAndSaveToken(token) },
            onError = { msg ->
                errorMessage = msg
                uiState = AuthUiState.LoggedOut
            },
            onCancel = { uiState = AuthUiState.LoggedOut }
        )
        return
    }

    when (val state = uiState) {
        AuthUiState.Checking, AuthUiState.Validating -> {
            AmbientBackdrop {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GlassCard(
                        cornerRadius = 26.dp,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TwitchGlitchBadge(size = 56.dp, cornerRadius = 18.dp)
                            Spacer(modifier = Modifier.height(18.dp))
                            CircularProgressIndicator(
                                color = TwitchPurpleLight,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = if (state == AuthUiState.Checking) "Проверка сессии..." else "Проверка токена...",
                                fontSize = 14.sp,
                                color = Color(0xFFEFEFF1)
                            )
                        }
                    }
                }
            }
        }

        AuthUiState.LoggedOut -> {
            LoginWelcomeView(
                errorMessage = errorMessage,
                onLoginClick = {
                    errorMessage = null
                    uiState = AuthUiState.LoggingInWebView
                },
                onManualTokenClick = { showManualDialog = true }
            )
        }

        is AuthUiState.LoggedIn -> {
            MinerDashboard(
                session = state.session,
                onLogout = {
                    MinerRepository.resetSessionOnLogout()
                    context.stopService(Intent(context, MinerForegroundService::class.java))
                    authStorage.clearSession()
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    errorMessage = null
                    uiState = AuthUiState.LoggedOut
                }
            )
        }

        AuthUiState.LoggingInWebView -> Unit
    }

    if (showManualDialog) {
        var manualToken by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            containerColor = Color(0xEE18102B),
            shape = RoundedCornerShape(26.dp),
            title = { Text("Ручной ввод auth-token", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Вставьте токен доступа (без слова OAuth):",
                        fontSize = 13.sp,
                        color = Color(0xFFB4A9CC)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showManualDialog = false
                        verifyAndSaveToken(manualToken)
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TwitchPurple)
                ) {
                    Text("Проверить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun LoginWelcomeView(
    errorMessage: String?,
    onLoginClick: () -> Unit,
    onManualTokenClick: () -> Unit
) {
    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(22.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TwitchGlitchBadge(size = 74.dp, cornerRadius = 22.dp)
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Twitch Drops Miner",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFEFEFF1)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Автоматический сбор дропов в фоне",
                fontSize = 13.sp,
                color = Color(0xFFB4A9CC)
            )
            Spacer(modifier = Modifier.height(22.dp))

            if (errorMessage != null) {
                Surface(
                    color = Color(0xBB3A161D),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF8A9B).copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                ) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF9AA8),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            GlassCard(
                cornerRadius = 26.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Вход не выполнен",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFEFEFF1)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Авторизуйтесь в аккаунте Twitch, чтобы отслеживать кампании и собирать награды",
                        fontSize = 12.sp,
                        color = Color(0xFFB4A9CC),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onLoginClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TwitchPurple)
                    ) {
                        Text("Войти через Twitch", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onManualTokenClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Ввести токен вручную", fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

private data class BottomNavTab(
    val title: String,
    val icon: ImageVector,
    val badgeCount: Int = 0
)

@Composable
private fun TelegramBottomBar(
    selectedTab: Int,
    channelsCount: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        BottomNavTab("Главная", Icons.Rounded.Home),
        BottomNavTab("Дропсы", Icons.Rounded.CardGiftcard),
        BottomNavTab("Каналы", Icons.Rounded.LiveTv, badgeCount = channelsCount),
        BottomNavTab("Приоритет", Icons.Rounded.Star)
    )

    Surface(
        color = GlassSurfaceStrong,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 18.dp,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.22f),
                    Color.White.copy(alpha = 0.06f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = selectedTab == index
                val pillBg by animateColorAsState(
                    targetValue = if (selected) TwitchPurple.copy(alpha = 0.28f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "pillBg"
                )
                val contentTint by animateColorAsState(
                    targetValue = if (selected) TwitchPurpleLight else Color(0xFFA69BBF),
                    animationSpec = tween(220),
                    label = "contentTint"
                )

                Surface(
                    color = pillBg,
                    shape = RoundedCornerShape(22.dp),
                    border = if (selected) BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.30f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(index) }
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = contentTint,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .size(22.dp)
                            )
                            if (tab.badgeCount > 0) {
                                Surface(
                                    color = if (selected) TwitchPurple else Color(0xFF34274E),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.title,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinerDashboard(
    session: TwitchSession,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val minerState by MinerRepository.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val isBatteryOptimized = remember(minerState.isRunning, showSettingsDialog) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    LaunchedEffect(session.userId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val st = MinerRepository.state.value
        if (!st.isRunning && !st.isUserPaused && !st.isAuthExpired) {
            val intent = Intent(context, MinerForegroundService::class.java).apply {
                action = MinerForegroundService.ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    AmbientBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                GlassCard(
                    cornerRadius = 22.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TwitchGlitchBadge(size = 38.dp, cornerRadius = 12.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Twitch Drops Miner",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEFEFF1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${session.login} • Забрано: ${minerState.claimedSessionCount} (всего: ${minerState.totalClaimedAllTime})",
                                fontSize = 11.sp,
                                color = Color(0xFFB4A9CC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = if (minerState.isRunning) {
                                EmeraldLive.copy(alpha = 0.16f)
                            } else {
                                TwitchPurple.copy(alpha = 0.24f)
                            },
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (minerState.isRunning) {
                                    EmeraldLive.copy(alpha = 0.40f)
                                } else {
                                    TwitchPurpleLight.copy(alpha = 0.35f)
                                }
                            ),
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (minerState.isRunning) {
                                        MinerRepository.pauseMiningByUser()
                                        context.stopService(Intent(context, MinerForegroundService::class.java))
                                    } else {
                                        MinerRepository.markResumedByUser()
                                        val intent = Intent(context, MinerForegroundService::class.java).apply {
                                            action = MinerForegroundService.ACTION_START
                                        }
                                        ContextCompat.startForegroundService(context, intent)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (minerState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (minerState.isRunning) "Пауза" else "Запустить",
                                    tint = if (minerState.isRunning) EmeraldLive else TwitchPurpleLight,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(
                                onClick = { MinerRepository.refreshCampaignsOnce(context, session) },
                                enabled = !minerState.isRefreshing
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Обновить",
                                    tint = if (minerState.isRefreshing) Color(0xFF7D7296) else Color(0xFFEFEFF1),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(onClick = { showSettingsDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Настройки",
                                    tint = Color(0xFFEFEFF1),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when (selectedTab) {
                        0 -> MainPcStyleTab(
                            minerState = minerState,
                            isBatteryOptimized = isBatteryOptimized,
                            bottomClearance = navBottomPadding + 88.dp,
                            onDisableBatteryOpt = {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                runCatching { context.startActivity(intent) }
                            },
                            onRelogin = onLogout
                        )

                        1 -> InventoryTab(
                            campaigns = minerState.campaigns,
                            priorityGames = minerState.priorityGames,
                            excludedGames = minerState.excludedGames,
                            selectedFilter = minerState.lastDropsFilter,
                            isRefreshing = minerState.isRefreshing,
                            bottomClearance = navBottomPadding + 92.dp,
                            onSelectFilter = { MinerRepository.setLastDropsFilter(it) },
                            onTogglePriority = { MinerRepository.togglePriorityGame(it) },
                            onToggleExclude = { MinerRepository.toggleExcludedGame(it) },
                            onManualClaim = { instanceId, benefitName, gameName ->
                                MinerRepository.manualClaimDrop(context, session, instanceId, benefitName, gameName)
                            },
                            onOpenLink = { url ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            }
                        )

                        2 -> ChannelsTab(
                            minerState = minerState,
                            bottomClearance = navBottomPadding + 92.dp,
                            onRefreshChannels = { MinerRepository.refreshActiveChannels(context, session) },
                            onSwitchChannel = { login -> MinerRepository.switchToChannel(login) },
                            onOpenLink = { url ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            }
                        )

                        3 -> PrioritiesTab(
                            campaigns = minerState.campaigns,
                            priorityGames = minerState.priorityGames,
                            excludedGames = minerState.excludedGames,
                            priorityMode = minerState.priorityMode,
                            isRunning = minerState.isRunning,
                            bottomClearance = navBottomPadding + 92.dp,
                            onSelectMode = { MinerRepository.setPriorityMode(it) },
                            onReapplyPriorities = { MinerRepository.reapplyPrioritiesNow() },
                            onAddPriority = { MinerRepository.addPriorityGame(it) },
                            onAddExcluded = { MinerRepository.addExcludedGame(it) },
                            onMove = { idx, delta -> MinerRepository.movePriorityGame(idx, delta) },
                            onRemovePriority = { MinerRepository.togglePriorityGame(it) },
                            onRemoveExcluded = { MinerRepository.toggleExcludedGame(it) }
                        )
                    }
                }
            }

            TelegramBottomBar(
                selectedTab = selectedTab,
                channelsCount = minerState.channels.size,
                onSelectTab = { selectedTab = it },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    if (showSettingsDialog) {
        SettingsDialog(
            minerState = minerState,
            isBatteryOptimized = isBatteryOptimized,
            onDismiss = { showSettingsDialog = false },
            onTogglePriorityOnly = { MinerRepository.setPriorityOnly(it) },
            onToggleSkipUnconnected = { MinerRepository.setSkipUnconnected(it) },
            onSyncHashes = { MinerRepository.forceSyncGqlHashes() },
            onDisableBatteryOpt = {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
                runCatching { context.startActivity(intent) }
            },
            onLogout = {
                showSettingsDialog = false
                onLogout()
            }
        )
    }
}

@Composable
private fun MainPcStyleTab(
    minerState: MinerUiState,
    isBatteryOptimized: Boolean,
    bottomClearance: Dp,
    onDisableBatteryOpt: () -> Unit,
    onRelogin: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusDotColor = when {
                            minerState.isAuthExpired -> Color(0xFFFF8A9B)
                            !minerState.isNetworkAvailable -> Color(0xFFFFCA28)
                            minerState.isRunning -> EmeraldLive
                            else -> Color(0xFF7D7296)
                        }
                        val statusTextColor = when {
                            minerState.isAuthExpired -> Color(0xFFFF8A9B)
                            !minerState.isNetworkAvailable -> Color(0xFFFFCA28)
                            minerState.isRunning -> EmeraldLive
                            else -> Color(0xFFEFEFF1)
                        }

                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = minerState.statusText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!minerState.activeGameName.isNullOrBlank()) {
                                val viewersText = if (minerState.activeChannelViewers > 0) {
                                    " • ${minerState.activeChannelViewers} зрит."
                                } else ""
                                Text(
                                    text = "${minerState.activeGameName}$viewersText",
                                    fontSize = 12.sp,
                                    color = TwitchPurpleLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = TwitchPurple.copy(alpha = 0.24f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.30f))
                    ) {
                        Text(
                            text = minerState.priorityMode.title,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TwitchPurpleLight,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (minerState.isAuthExpired) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x33FF8A9B),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x66FF8A9B)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onRelogin)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFF8A9B),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Токен Twitch истёк — нажмите, чтобы войти заново",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFFF9AA8)
                            )
                        }
                    }
                } else if (!minerState.isNetworkAvailable) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x33FFCA28),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x66FFCA28)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = Color(0xFFFFCA28),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Нет интернета — майнер автоматически продолжит при появлении сети",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFFFCA28)
                            )
                        }
                    }
                } else if (isBatteryOptimized) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x33FFCA28),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x66FFCA28)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onDisableBatteryOpt)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryAlert,
                                contentDescription = null,
                                tint = Color(0xFFFFCA28),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Отключить контроль батареи для фона",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFFFCA28)
                            )
                        }
                    }
                }
            }
        }

        GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "ПРОГРЕСС КАМПАНИИ",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = Color(0xFFB4A9CC)
                )

                val camp = minerState.activeCampaign
                if (camp != null) {
                    val campPct = camp.campaignProgressFraction * 100f
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!camp.gameBoxArtUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = camp.gameBoxArtUrl,
                                contentDescription = camp.gameName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 48.dp, height = 64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF281C42))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${camp.gameName} — ${camp.name}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFEFEFF1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f%% (%d/%d)",
                                        campPct,
                                        camp.claimedDropsCount,
                                        camp.totalDropsCount
                                    ),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldLive
                                )
                                Text(
                                    text = "осталось ${formatMinutesAsClock(camp.campaignRemainingMinutes)}",
                                    fontSize = 12.sp,
                                    color = Color(0xFFB4A9CC)
                                )
                            }
                            GlassProgressBar(
                                progress = camp.campaignProgressFraction,
                                height = 8.dp,
                                fillColors = listOf(EmeraldLive, Color(0xFF00BFA5))
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Нет активной кампании",
                        fontSize = 13.sp,
                        color = Color(0xFF8A7FA3)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                val drop = minerState.activeDrop
                if (drop != null && drop.requiredMinutes > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!drop.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = drop.imageUrl,
                                contentDescription = drop.benefitName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF281C42))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TwitchPurple.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CardGiftcard,
                                    contentDescription = null,
                                    tint = TwitchPurpleLight,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Дроп: ${drop.benefitName}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TwitchPurpleLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f%% (%d/%d мин)",
                                        drop.progressPercent,
                                        drop.watchedClamped,
                                        drop.requiredMinutes
                                    ),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldLive
                                )
                                Text(
                                    text = "осталось ${formatMinutesAsClock(drop.remainingMinutes)}",
                                    fontSize = 12.sp,
                                    color = Color(0xFFB4A9CC)
                                )
                            }
                            GlassProgressBar(
                                progress = drop.progressFraction,
                                height = 8.dp,
                                fillColors = listOf(TwitchPurpleLight, TwitchPurple)
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (minerState.isUserPaused) "Майнер на паузе" else "Ожидание выбора дропа...",
                        fontSize = 12.sp,
                        color = Color(0xFF8A7FA3)
                    )
                }
            }
        }

        GlassCard(
            cornerRadius = 22.dp,
            containerColor = Color(0x88140C24),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = TwitchPurpleLight,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "OUTPUT / ЛОГИ",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFFB4A9CC)
                        )
                    }

                    if (minerState.logs.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    val text = MinerRepository.getLogsText()
                                    if (text.isNotBlank()) {
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText("TDM Logs", text))
                                        Toast.makeText(context, "Логи скопированы", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Копировать логи",
                                    tint = Color(0xFFB4A9CC),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { MinerRepository.clearLogs() },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Очистить логи",
                                    tint = Color(0xFFB4A9CC),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (minerState.logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (minerState.isUserPaused) "Майнер приостановлен" else "Логи пока пусты",
                            color = Color(0xFF8A7FA3),
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(minerState.logs.asReversed()) { line ->
                            val lineColor = when {
                                line.contains("ЗАБРАН ДРОП") ||
                                    line.contains("Просмотр подтверждён") ||
                                    line.contains("Майнер запущен") ||
                                    line.contains("Дроп готов") ||
                                    line.contains("Дроп выполнен") ||
                                    line.contains("Интернет восстановлен") -> EmeraldLive

                                line.contains("Ошибка", ignoreCase = true) ||
                                    line.contains("прервался", ignoreCase = true) ||
                                    line.contains("недоступен", ignoreCase = true) ||
                                    line.contains("потеряно", ignoreCase = true) ||
                                    line.contains("истекла", ignoreCase = true) ||
                                    line.contains("Не удалось", ignoreCase = true) ||
                                    line.contains("PersistedQueryNotFound", ignoreCase = true) -> Color(0xFFFF8A9B)

                                line.contains("Прогресс") ||
                                    line.contains("Инвентарь") ||
                                    line.contains("засчитывает") ||
                                    line.contains("Отслеживается дроп") ||
                                    line.contains("Режим выбора") ||
                                    line.contains("Переоцениваю") -> TwitchPurpleLight

                                line.contains("Пауза") ||
                                    line.contains("Ожидаю") ||
                                    line.contains("остановлен") ||
                                    line.contains("не начался") ||
                                    line.contains("не растёт") ||
                                    line.contains("уже был") ||
                                    line.contains("не подтвердил") ||
                                    line.contains("API показал") ||
                                    line.contains("API вернул") ||
                                    line.contains("Нет доступных") ||
                                    line.contains("Нет живых") -> Color(0xFFFFCA28)

                                line.contains("Смотрим ") ||
                                    line.contains("Переключаюсь") ||
                                    line.contains("Загружено кампаний") ||
                                    line.contains("Список каналов обновлён") ||
                                    line.contains("Синхронизация GQL") ||
                                    line.contains("Использую свежий") -> Color(0xFF7DD3FC)

                                else -> Color(0xFFDCD6EB)
                            }
                            Text(
                                text = line,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = lineColor,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelsTab(
    minerState: MinerUiState,
    bottomClearance: Dp,
    onRefreshChannels: () -> Unit,
    onSwitchChannel: (String) -> Unit,
    onOpenLink: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        GlassCard(
            cornerRadius = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = minerState.activeCampaign?.gameName ?: "Каналы",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TwitchPurpleLight
                    )
                    Text(
                        text = if (minerState.activeChannelLogin != null) {
                            "Сейчас смотрим: ${minerState.activeChannelLogin}"
                        } else {
                            "Нажмите Switch для ручного выбора стримера"
                        },
                        fontSize = 12.sp,
                        color = Color(0xFFB4A9CC)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = TwitchPurple.copy(alpha = 0.24f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onRefreshChannels)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = TwitchPurpleLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Обновить",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFEFEFF1)
                        )
                    }
                }
            }
        }

        if (minerState.channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomClearance),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(cornerRadius = 22.dp, modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Список каналов появится сразу после выбора активной кампании.",
                        color = Color(0xFFB4A9CC),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(22.dp)
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(minerState.channels, key = { it.channelId }) { stream ->
                val isCurrent = stream.channelLogin.equals(minerState.activeChannelLogin, ignoreCase = true)
                ChannelRowItem(
                    stream = stream,
                    isCurrent = isCurrent,
                    canSwitch = minerState.isRunning && !isCurrent,
                    onSwitch = { onSwitchChannel(stream.channelLogin) },
                    onOpenChannel = { onOpenLink("https://www.twitch.tv/${stream.channelLogin}") }
                )
            }
        }
    }
}

@Composable
private fun ChannelRowItem(
    stream: LiveStreamCandidate,
    isCurrent: Boolean,
    canSwitch: Boolean,
    onSwitch: () -> Unit,
    onOpenChannel: () -> Unit
) {
    GlassCard(
        cornerRadius = 20.dp,
        containerColor = if (isCurrent) Color(0xAA291A47) else GlassSurface,
        borderColor = if (isCurrent) TwitchPurpleLight.copy(alpha = 0.55f) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenChannel)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(EmeraldLive)
            )
            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stream.displayName,
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) TwitchPurpleLight else Color(0xFFEFEFF1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${stream.gameName} • ${stream.viewers} зрит.",
                    fontSize = 11.sp,
                    color = Color(0xFFB4A9CC),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (stream.title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stream.title,
                        fontSize = 11.sp,
                        color = Color(0xFF8E82A8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (canSwitch) {
                Surface(
                    color = TwitchPurple.copy(alpha = 0.24f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onSwitch)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Переключиться",
                            tint = TwitchPurpleLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Switch",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFEFEFF1)
                        )
                    }
                }
            } else if (isCurrent) {
                Surface(
                    color = EmeraldLive.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.40f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = EmeraldLive,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Активен",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldLive
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InventoryTab(
    campaigns: List<DropCampaignUi>,
    priorityGames: List<String>,
    excludedGames: List<String>,
    selectedFilter: CampaignFilter,
    isRefreshing: Boolean,
    bottomClearance: Dp,
    onSelectFilter: (CampaignFilter) -> Unit,
    onTogglePriority: (String) -> Unit,
    onToggleExclude: (String) -> Unit,
    onManualClaim: (String, String, String) -> Unit,
    onOpenLink: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var hideSubOnly by remember { mutableStateOf(false) }

    val filtered = remember(campaigns, searchQuery, selectedFilter, priorityGames, hideSubOnly) {
        campaigns.filter { c ->
            val matchesQuery = searchQuery.isBlank() ||
                c.gameName.contains(searchQuery, ignoreCase = true) ||
                c.name.contains(searchQuery, ignoreCase = true)

            val inPriority = priorityGames.any { it.equals(c.gameName, ignoreCase = true) }
            val matchesFilter = when (selectedFilter) {
                CampaignFilter.ALL -> true
                CampaignFilter.ACTIVE -> inPriority && c.isActive && c.hasUnclaimedDrops
                CampaignFilter.COMPLETED -> inPriority && c.isActive && c.hasTimeBasedDrops && !c.hasUnclaimedDrops
            }
            val matchesSub = !hideSubOnly || !c.isSubOnly
            matchesQuery && matchesFilter && matchesSub
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = { Text("Поиск по игре или кампании...", fontSize = 13.sp, color = Color(0xFF9E92B8)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Очистить", modifier = Modifier.size(18.dp))
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = GlassSurface,
                unfocusedContainerColor = GlassSurface,
                focusedBorderColor = TwitchPurpleLight.copy(alpha = 0.65f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(18.dp)
        )

        Surface(
            color = GlassSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CampaignFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    Surface(
                        color = if (selected) TwitchPurple else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectFilter(filter) }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = filter.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else Color(0xFFB4A9CC)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Найдено кампаний: ${filtered.size}",
                fontSize = 11.sp,
                color = Color(0xFF9E92B8)
            )
            Surface(
                color = if (hideSubOnly) TwitchPurple.copy(alpha = 0.28f) else GlassSurface,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (hideSubOnly) TwitchPurpleLight.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f)
                ),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { hideSubOnly = !hideSubOnly }
            ) {
                Text(
                    text = if (hideSubOnly) "Подписки скрыты" else "Скрыть подписки",
                    fontSize = 11.sp,
                    color = if (hideSubOnly) TwitchPurpleLight else Color(0xFFB4A9CC),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (isRefreshing && campaigns.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomClearance),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = TwitchPurpleLight)
            }
            return@Column
        }

        if (filtered.isEmpty()) {
            val emptyMsg = when {
                selectedFilter != CampaignFilter.ALL && priorityGames.isEmpty() ->
                    "В вашем списке приоритетов пока нет игр.\nНажмите ★ на нужных играх во вкладке «Все» или добавьте их в «Приоритет»."
                selectedFilter == CampaignFilter.ACTIVE ->
                    "По вашим приоритетным играм сейчас нет активных неполученных дропов."
                selectedFilter == CampaignFilter.COMPLETED ->
                    "По вашим приоритетным играм пока нет полностью выполненных активных кампаний."
                else -> "Ничего не найдено"
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomClearance),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(cornerRadius = 22.dp, modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = emptyMsg,
                        color = Color(0xFFB4A9CC),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(22.dp)
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { camp ->
                val isPriority = priorityGames.any { it.equals(camp.gameName, ignoreCase = true) }
                val isExcluded = excludedGames.any { it.equals(camp.gameName, ignoreCase = true) }

                PcStyleInventoryCampaignCard(
                    camp = camp,
                    isPriority = isPriority,
                    isExcluded = isExcluded,
                    onTogglePriority = { onTogglePriority(camp.gameName) },
                    onToggleExclude = { onToggleExclude(camp.gameName) },
                    onManualClaim = onManualClaim,
                    onOpenLink = onOpenLink
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PcStyleInventoryCampaignCard(
    camp: DropCampaignUi,
    isPriority: Boolean,
    isExcluded: Boolean,
    onTogglePriority: () -> Unit,
    onToggleExclude: () -> Unit,
    onManualClaim: (String, String, String) -> Unit,
    onOpenLink: (String) -> Unit
) {
    var channelsExpanded by remember(camp.id) { mutableStateOf(false) }

    GlassCard(
        cornerRadius = 22.dp,
        containerColor = if (isExcluded) Color(0x99281523) else GlassSurface,
        borderColor = if (isExcluded) Color(0x44FF8A9B) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${camp.gameName} — ${camp.name}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isExcluded) Color(0xFFB4A9CC) else TwitchPurpleLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            onOpenLink("https://www.twitch.tv/drops/campaigns?dropID=${camp.id}")
                        }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = if (isPriority) Color(0x28FFCA28) else Color.White.copy(alpha = 0.08f),
                    shape = CircleShape,
                    modifier = Modifier.size(32.dp)
                ) {
                    IconButton(onClick = onTogglePriority) {
                        Icon(
                            imageVector = if (isPriority) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Приоритет",
                            tint = if (isPriority) Color(0xFFFFCA28) else Color(0xFFB4A9CC),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = if (isExcluded) Color(0x28FF8A9B) else Color.White.copy(alpha = 0.08f),
                    shape = CircleShape,
                    modifier = Modifier.size(32.dp)
                ) {
                    IconButton(onClick = onToggleExclude) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = "Исключить",
                            tint = if (isExcluded) Color(0xFFFF8A9B) else Color(0xFF8E82A8),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (!camp.gameBoxArtUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = camp.gameBoxArtUrl,
                        contentDescription = camp.gameName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 60.dp, height = 80.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF281C42))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = if (camp.isActive) EmeraldLive.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                            shape = CircleShape
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (camp.isActive) "Active" else "Upcoming",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (camp.isActive) EmeraldLive else Color(0xFFB4A9CC)
                                )
                                if (camp.isActive) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = EmeraldLive,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        if (camp.isSubOnly) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = TwitchPurple.copy(alpha = 0.20f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "За подписку",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TwitchPurpleLight,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "До: ${formatDate(camp.endsAtEpochMs)}",
                        fontSize = 12.sp,
                        color = Color(0xFFDCD6EB)
                    )

                    if (camp.hasTimeBasedDrops) {
                        val summaryText = if (!camp.hasUnclaimedDrops) {
                            "Награды: ${camp.claimedDropsCount}/${camp.totalDropsCount} • все получены"
                        } else {
                            "Награды: ${camp.claimedDropsCount}/${camp.totalDropsCount} • осталось ${formatMinutesAsClock(camp.campaignRemainingMinutes)}"
                        }
                        Text(
                            text = summaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (!camp.hasUnclaimedDrops) EmeraldLive else Color(0xFFB4A9CC)
                        )
                    }

                    if (camp.aclEnabled && camp.allowedChannels.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { channelsExpanded = !channelsExpanded }
                        ) {
                            Text(
                                text = "Участвуют каналы (${camp.allowedChannels.size})",
                                fontSize = 12.sp,
                                color = TwitchPurpleLight
                            )
                            Icon(
                                imageVector = if (channelsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = TwitchPurpleLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Каналы: Все стримеры категории",
                                fontSize = 12.sp,
                                color = Color(0xFFB4A9CC)
                            )
                            if (camp.gameSlug.isNotBlank()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.OpenInNew,
                                    contentDescription = "Открыть на Twitch",
                                    tint = TwitchPurpleLight,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable {
                                            onOpenLink("https://www.twitch.tv/directory/category/${camp.gameSlug}?filter=drops")
                                        }
                                )
                            }
                        }
                    }

                    if (!camp.isAccountConnected) {
                        Text(
                            text = "Аккаунт не привязан",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFFFCA28)
                        )
                    }
                }
            }

            if (camp.aclEnabled && camp.allowedChannels.isNotEmpty()) {
                val visibleChannels = if (channelsExpanded) {
                    camp.allowedChannels
                } else {
                    camp.allowedChannels.take(4)
                }

                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    visibleChannels.forEach { ch ->
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = CircleShape,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onOpenLink("https://www.twitch.tv/${ch.login}") }
                        ) {
                            Text(
                                text = ch.displayName,
                                fontSize = 11.sp,
                                color = Color(0xFFEFEFF1),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!channelsExpanded && camp.allowedChannels.size > 4) {
                        Surface(
                            color = TwitchPurple.copy(alpha = 0.24f),
                            shape = CircleShape,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { channelsExpanded = true }
                        ) {
                            Text(
                                text = "+ ещё ${camp.allowedChannels.size - 4}",
                                fontSize = 11.sp,
                                color = TwitchPurpleLight,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (!camp.isAccountConnected && !camp.accountLinkUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onOpenLink(camp.accountLinkUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    contentPadding = PaddingValues(vertical = 7.dp)
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Привязать игровой аккаунт", fontSize = 12.sp)
                }
            }

            if (camp.drops.isNotEmpty()) {
                val rewardTiles = remember(camp.drops) {
                    camp.drops.flatMap { drop ->
                        if (drop.benefits.isEmpty()) {
                            listOf(drop to DropBenefitUi(drop.benefitId, drop.benefitName, drop.imageUrl))
                        } else {
                            drop.benefits.map { benefit -> drop to benefit }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(
                        items = rewardTiles,
                        key = { index, (drop, benefit) -> "${drop.id}_${index}_${benefit.id}" }
                    ) { _, (drop, benefit) ->
                        DropTileCard(
                            drop = drop,
                            displayTitle = benefit.name,
                            displayImageUrl = benefit.imageUrl,
                            onCardClick = {
                                onOpenLink("https://www.twitch.tv/drops/campaigns?dropID=${camp.id}")
                            },
                            onManualClaim = {
                                val inst = drop.dropInstanceId
                                if (!inst.isNullOrBlank()) {
                                    onManualClaim(inst, benefit.name, camp.gameName)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DropTileCard(
    drop: TimedDropUi,
    displayTitle: String = drop.benefitName,
    displayImageUrl: String? = drop.imageUrl,
    onCardClick: () -> Unit,
    onManualClaim: () -> Unit
) {
    Surface(
        color = Color(0x88140C24),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (drop.isClaimed) EmeraldLive.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.10f)
        ),
        modifier = Modifier
            .width(128.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = displayTitle,
                fontSize = 11.sp,
                color = Color(0xFFEFEFF1),
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp
            )

            Spacer(modifier = Modifier.height(7.dp))

            if (!displayImageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = displayImageUrl,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF281C42))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF281C42))
                )
            }

            Spacer(modifier = Modifier.height(7.dp))

            if (drop.isClaimed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Получен",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldLive
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = EmeraldLive,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else if (drop.canClaim) {
                Button(
                    onClick = onManualClaim,
                    colors = ButtonDefaults.buttonColors(containerColor = TwitchPurple),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    shape = CircleShape,
                    modifier = Modifier.height(26.dp)
                ) {
                    Text("Забрать", fontSize = 11.sp)
                }
            } else if (drop.isSubOnly) {
                val subLabel = if (drop.requiredSubs > 0) {
                    "Подписка (${drop.requiredSubs}x)"
                } else {
                    "За подписку"
                }
                Surface(
                    color = TwitchPurple.copy(alpha = 0.18f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.30f))
                ) {
                    Text(
                        text = subLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TwitchPurpleLight,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1
                    )
                }
            } else {
                GlassProgressBar(
                    progress = drop.progressFraction,
                    height = 5.dp,
                    fillColors = listOf(TwitchPurpleLight, TwitchPurple)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "%.1f%% из %dм",
                        drop.progressPercent,
                        drop.requiredMinutes
                    ),
                    fontSize = 10.sp,
                    color = Color(0xFFB4A9CC),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PrioritiesTab(
    campaigns: List<DropCampaignUi>,
    priorityGames: List<String>,
    excludedGames: List<String>,
    priorityMode: PriorityMode,
    isRunning: Boolean,
    bottomClearance: Dp,
    onSelectMode: (PriorityMode) -> Unit,
    onReapplyPriorities: () -> Unit,
    onAddPriority: (String) -> Unit,
    onAddExcluded: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemovePriority: (String) -> Unit,
    onRemoveExcluded: (String) -> Unit
) {
    var gameQuery by remember { mutableStateOf("") }

    val allKnownGames = remember(campaigns) {
        campaigns.map { it.gameName }.distinctBy { it.lowercase() }.sorted()
    }

    val suggestions = remember(gameQuery, allKnownGames, priorityGames, excludedGames) {
        val q = gameQuery.trim()
        if (q.isEmpty()) emptyList()
        else allKnownGames.filter { name ->
            name.contains(q, ignoreCase = true) &&
                priorityGames.none { it.equals(name, ignoreCase = true) } &&
                excludedGames.none { it.equals(name, ignoreCase = true) }
        }.take(8)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Режим выбора кампании",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TwitchPurpleLight
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PriorityMode.entries.forEach { mode ->
                        val selected = priorityMode == mode
                        Surface(
                            color = if (selected) TwitchPurple.copy(alpha = 0.22f) else Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectMode(mode) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectMode(mode) },
                                    colors = RadioButtonDefaults.colors(selectedColor = TwitchPurpleLight)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFEFEFF1))
                                    Text(mode.subtitle, fontSize = 11.sp, color = Color(0xFFB4A9CC))
                                }
                            }
                        }
                    }

                    if (isRunning) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onReapplyPriorities,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, TwitchPurpleLight.copy(alpha = 0.35f))
                        ) {
                            Text("Применить приоритеты сейчас", fontSize = 12.sp, color = TwitchPurpleLight)
                        }
                    }
                }
            }
        }

        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = gameQuery,
                    onValueChange = { gameQuery = it },
                    singleLine = true,
                    placeholder = { Text("Введите игру для приоритета или исключения...", fontSize = 13.sp, color = Color(0xFF9E92B8)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                    trailingIcon = {
                        if (gameQuery.isNotEmpty()) {
                            IconButton(onClick = { gameQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Очистить", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GlassSurface,
                        unfocusedContainerColor = GlassSurface,
                        focusedBorderColor = TwitchPurpleLight.copy(alpha = 0.65f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                )

                val trimmed = gameQuery.trim()
                val exactInSuggestions = suggestions.any { it.equals(trimmed, ignoreCase = true) }

                if (suggestions.isNotEmpty() || (trimmed.isNotEmpty() && !exactInSuggestions)) {
                    GlassCard(
                        cornerRadius = 18.dp,
                        containerColor = Color(0xCC211638),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            suggestions.forEach { gameName ->
                                SuggestionRow(
                                    label = gameName,
                                    onAddPriority = {
                                        onAddPriority(gameName)
                                        gameQuery = ""
                                    },
                                    onAddExcluded = {
                                        onAddExcluded(gameName)
                                        gameQuery = ""
                                    }
                                )
                            }
                            if (trimmed.isNotEmpty() && !exactInSuggestions) {
                                SuggestionRow(
                                    label = "Добавить: $trimmed",
                                    onAddPriority = {
                                        onAddPriority(trimmed)
                                        gameQuery = ""
                                    },
                                    onAddExcluded = {
                                        onAddExcluded(trimmed)
                                        gameQuery = ""
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Приоритет майнинга (сверху вниз)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = TwitchPurpleLight,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (priorityGames.isEmpty()) {
            item {
                GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Список приоритетов пуст. Найдите игру в поиске выше или нажмите ★ во вкладке «Дропсы».",
                        color = Color(0xFFB4A9CC),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            itemsIndexed(priorityGames) { index, game ->
                GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}. $game",
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFEFEFF1)
                        )
                        IconButton(onClick = { onMove(index, -1) }, enabled = index > 0) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Выше")
                        }
                        IconButton(onClick = { onMove(index, 1) }, enabled = index < priorityGames.lastIndex) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Ниже")
                        }
                        IconButton(onClick = { onRemovePriority(game) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Удалить", tint = Color(0xFFFF8A9B))
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Исключения / Чёрный список (${excludedGames.size})",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFF8A9B),
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        if (excludedGames.isEmpty()) {
            item {
                Text(
                    text = "Исключений пока нет. Нажмите значок глаза в поиске выше или в карточке игры.",
                    color = Color(0xFF8E82A8),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        } else {
            items(excludedGames) { game ->
                GlassCard(
                    cornerRadius = 18.dp,
                    containerColor = Color(0x99281523),
                    borderColor = Color(0x44FF8A9B),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = game,
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp,
                            color = Color(0xFFEFEFF1)
                        )
                        IconButton(onClick = { onRemoveExcluded(game) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Убрать", tint = Color(0xFFEFEFF1))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    label: String,
    onAddPriority: () -> Unit,
    onAddExcluded: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = Color(0xFFEFEFF1),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onAddPriority, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = "В приоритет",
                tint = Color(0xFFFFCA28),
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onAddExcluded, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.VisibilityOff,
                contentDescription = "В исключения",
                tint = Color(0xFFFF8A9B),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SettingsDialog(
    minerState: MinerUiState,
    isBatteryOptimized: Boolean,
    onDismiss: () -> Unit,
    onTogglePriorityOnly: (Boolean) -> Unit,
    onToggleSkipUnconnected: (Boolean) -> Unit,
    onSyncHashes: () -> Unit,
    onDisableBatteryOpt: () -> Unit,
    onLogout: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xEE18102B),
        shape = RoundedCornerShape(26.dp),
        title = { Text("Настройки майнера", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Только приоритетные игры", fontSize = 14.sp)
                        Text(
                            "Не переключаться на другие игры после списка.",
                            fontSize = 11.sp,
                            color = Color(0xFFB4A9CC)
                        )
                    }
                    Switch(checked = minerState.priorityOnly, onCheckedChange = onTogglePriorityOnly)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Только привязанные аккаунты", fontSize = 14.sp)
                        Text(
                            "Пропускать игры, где аккаунт ещё не привязан к Twitch.",
                            fontSize = 11.sp,
                            color = Color(0xFFB4A9CC)
                        )
                    }
                    Switch(checked = minerState.skipUnconnected, onCheckedChange = onToggleSkipUnconnected)
                }

                Surface(
                    color = Color.White.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = "GQL-хеши: ${minerState.gqlSyncStatusText}",
                            fontSize = 12.sp,
                            color = TwitchPurpleLight,
                            fontWeight = FontWeight.Medium
                        )
                        if (minerState.lastGqlSyncMs > 0L) {
                            Text(
                                text = "Обновлено: ${formatDate(minerState.lastGqlSyncMs)}",
                                fontSize = 11.sp,
                                color = Color(0xFFB4A9CC)
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSyncHashes,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Text("Обновить GQL-хеши с DevilXD")
                }

                if (isBatteryOptimized) {
                    OutlinedButton(
                        onClick = onDisableBatteryOpt,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x66FFCA28))
                    ) {
                        Text("Разрешить работу без контроля батареи", color = Color(0xFFFFCA28))
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF8A9B).copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8A9B))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Выйти из аккаунта")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TwitchPurple)
            ) {
                Text("Готово")
            }
        }
    )
}
