package com.tdm.android.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tdm.android.network.TwitchAuthApi
import java.util.concurrent.atomic.AtomicBoolean

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TwitchLoginScreen(
    onTokenCaptured: (String) -> Unit,
    onError: (String) -> Unit,
    onCancel: () -> Unit
) {
    var loadProgress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(TwitchAuthApi.OAUTH_AUTHORIZE_URL) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var desktopMode by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultMobileUa by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    val handled = remember { AtomicBoolean(false) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && canGoBack && wv.canGoBack()) {
            wv.goBack()
        } else {
            onCancel()
        }
    }

    fun checkUrl(url: String?): Boolean {
        val parsed = parseAuthUrl(url) ?: return false
        when (parsed) {
            is AuthRedirectResult.Token -> {
                if (handled.compareAndSet(false, true)) {
                    onTokenCaptured(parsed.value)
                }
                return true
            }
            is AuthRedirectResult.Error -> {
                if (handled.compareAndSet(false, true)) {
                    onError(parsed.message)
                }
                return true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF08080C))
    ) {
        // Фоновое неоновое свечение под полупрозрачной шапкой
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF9146FF).copy(alpha = 0.28f),
                            Color(0xFF6D28D9).copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Стеклянная верхняя панель с закруглениями
            Surface(
                color = Color(0xAA161621),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.05f)
                        )
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.07f),
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(onClick = onCancel) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Закрыть",
                                    tint = Color(0xFFEFEFF1),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Вход в Twitch",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEFEFF1)
                            )
                            Text(
                                text = currentUrl,
                                fontSize = 11.sp,
                                color = Color(0xFFA1A1B5),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Surface(
                            color = if (desktopMode) Color(0xFF9146FF).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.07f),
                            shape = CircleShape,
                            border = if (desktopMode) BorderStroke(1.dp, Color(0xFFBF94FF).copy(alpha = 0.5f)) else null,
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val wv = webViewRef ?: return@IconButton
                                    desktopMode = !desktopMode
                                    wv.settings.userAgentString =
                                        if (desktopMode) DESKTOP_USER_AGENT else defaultMobileUa
                                    pageError = null
                                    wv.loadUrl(TwitchAuthApi.OAUTH_AUTHORIZE_URL)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Computer,
                                    contentDescription = "ПК-версия",
                                    tint = if (desktopMode) Color(0xFFBF94FF) else Color(0xFFEFEFF1),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Surface(
                            color = Color.White.copy(alpha = 0.07f),
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    pageError = null
                                    webViewRef?.reload()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Обновить",
                                    tint = Color(0xFFEFEFF1),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    if (loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .padding(bottom = 8.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFFBF94FF),
                            trackColor = Color.White.copy(alpha = 0.08f)
                        )
                    }
                }
            }

            if (pageError != null) {
                Surface(
                    color = Color(0xBB3A161D),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF8A9B).copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = pageError.orEmpty(),
                        color = Color(0xFFFF9AA8),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Surface(
                color = Color(0xFF0E0E13),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#0E0E13"))

                            defaultMobileUa = settings.userAgentString.replace("; wv", "")
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(false)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.userAgentString = defaultMobileUa

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString()
                                    if (checkUrl(url)) return true
                                    if (url != null && !url.startsWith("http://") && !url.startsWith("https://")) {
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    pageError = null
                                    checkUrl(url)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    checkUrl(url)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    checkUrl(url)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        pageError = "Ошибка загрузки: ${error?.description ?: "неизвестно"}"
                                    }
                                }
                            }

                            webViewRef = this
                            loadUrl(TwitchAuthApi.OAUTH_AUTHORIZE_URL)
                        }
                    },
                    onRelease = { webView ->
                        webView.stopLoading()
                        webView.destroy()
                    }
                )
            }
        }
    }
}

private sealed interface AuthRedirectResult {
    data class Token(val value: String) : AuthRedirectResult
    data class Error(val message: String) : AuthRedirectResult
}

private fun parseAuthUrl(url: String?): AuthRedirectResult? {
    if (url.isNullOrBlank()) return null
    val uri = Uri.parse(url)
    val host = uri.host?.lowercase() ?: return null
    if (host != "twitch.tv" && !host.endsWith(".twitch.tv")) return null

    val fragment = uri.fragment
    if (!fragment.isNullOrBlank()) {
        val params = fragment.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx > 0) part.substring(0, idx) to Uri.decode(part.substring(idx + 1))
            else null
        }.toMap()

        val token = params["access_token"]
        if (!token.isNullOrBlank()) {
            return AuthRedirectResult.Token(token)
        }
        val error = params["error_description"] ?: params["error"]
        if (!error.isNullOrBlank()) {
            return AuthRedirectResult.Error("Авторизация отклонена: $error")
        }
    }

    val queryToken = uri.getQueryParameter("access_token")
    if (!queryToken.isNullOrBlank()) {
        return AuthRedirectResult.Token(queryToken)
    }

    return null
}
