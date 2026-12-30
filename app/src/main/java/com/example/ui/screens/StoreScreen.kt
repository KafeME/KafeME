package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppStyle
import com.example.data.model.EmulatorSettings
import com.example.data.model.J2meGame
import com.example.engine.symbian.SymbianDeviceManager
import com.example.viewmodel.StoreInstallEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

private const val STORE_ORIGIN_HOST = "appassets.androidplatform.net"
private const val STORE_ENTRY_URL = "https://$STORE_ORIGIN_HOST/store/index.html?embedded=1"

private fun fetchLiveAssetBaseFromGit(): String = runCatching {
    val url = URL("https://github.com/KafeME/KafeME-DB.git/info/refs?service=git-upload-pack")
    val conn = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 4_000
        readTimeout = 4_000
        useCaches = false
        setRequestProperty("Cache-Control", "no-cache")
        setRequestProperty("User-Agent", "KafeME-Android/1.0")
    }
    try {
        if (conn.responseCode !in 200..299) return@runCatching ""
        val body = conn.inputStream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        val match = Regex("""([0-9a-f]{40}) refs/heads/main(?:\u0000|\n|\r|$)""").find(body)
        val sha = match?.groupValues?.get(1) ?: return@runCatching ""
        "https://raw.githubusercontent.com/KafeME/KafeME-DB/$sha/"
    } finally {
        conn.disconnect()
    }
}.getOrDefault("")

/**
 * Full-bleed App Store–style J2ME & Symbian Store screen hosted inside an Android WebView.
 *
 * - Renders an instant native Compose shimmer skeleton on frame 0 so switching to the Store tab
 *   never flashes a black screen while Chromium boots.
 * - Loads the storefront shell from `assets/store/` over a secure intercepted HTTPS origin while
 *   fetching live `catalog.json`, icons, banners, and ROMs from `KafeME/KafeME-DB` off the
 *   WebView main thread via [KafeMEBridge.requestLiveAssetBase].
 * - Dynamically synchronizes KafeME (Material 3 Expressive) vs Liquid Glass (iOS 26/27) themes,
 *   dark/light polarity, accent color, safe-area insets, Search queries, and installed-game states.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StoreScreen(
    settings: EmulatorSettings,
    isDarkTheme: Boolean,
    accentHex: String?,
    games: List<J2meGame>,
    searchQuery: String,
    installEvent: StoreInstallEvent?,
    onDownloadStoreGame: (
        key: String,
        title: String,
        fileName: String,
        downloadUrl: String,
        iconUrl: String?,
        expectedSha256: String?,
        resolutionHint: String?,
        platform: String,
        vendor: String,
        linkedJ2meId: String?
    ) -> Unit,
    onOpenInstalledGame: (Long) -> Unit,
    onSwitchTab: (String) -> Unit,
    onConsumeInstallEvent: (Long) -> Unit = {},
    hasActiveDownloads: Boolean = false,
    activeDownloadKeys: Set<String> = emptySet(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val statusTopPx = with(density) { statusTopDp.toPx().toInt() }
    val navBottomPx = with(density) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx().toInt()
    }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscapeStore = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Let Store content flow edge-to-edge behind the floating navbar while preserving bottom scroll clearance
    val floatingBarOffsetPx = with(density) {
        val bottomDp = when {
            isLandscapeStore && hasActiveDownloads -> 112f
            isLandscapeStore -> 96f
            else -> 96f
        }
        (bottomDp * density.density).toInt()
    }
    val safeBottomPx = navBottomPx + floatingBarOffsetPx
    val safeEndDp = 0

    val isLiquid = settings.appStyle == AppStyle.LIQUID_GLASS
    val styleKey = if (isLiquid) "liquid_glass" else "kafeme"
    val themeKey = if (isDarkTheme) "dark" else "light"
    val pureBlack = settings.effectivePureBlackBackground

    // Match Store CSS exact base background so there is zero color flash during handoff
    val storeBgColor = remember(isLiquid, isDarkTheme, pureBlack) {
        when {
            !isDarkTheme && isLiquid -> Color(0xFFE6E6EC)
            !isDarkTheme -> Color(0xFFF6F6FB)
            isLiquid || pureBlack -> Color(0xFF000000)
            else -> Color(0xFF111217)
        }
    }
    val storeBgInt = remember(isLiquid, isDarkTheme, pureBlack) {
        when {
            !isDarkTheme && isLiquid -> AndroidColor.parseColor("#E6E6EC")
            !isDarkTheme -> AndroidColor.parseColor("#F6F6FB")
            isLiquid || pureBlack -> AndroidColor.BLACK
            else -> AndroidColor.parseColor("#111217")
        }
    }

    val effectiveProgressiveBlur = settings.effectiveProgressiveBlur
    val showNsfw = settings.showNsfwListings
    val currentConfigJson = remember(styleKey, themeKey, accentHex, pureBlack, effectiveProgressiveBlur, showNsfw, statusTopPx, safeBottomPx, safeEndDp, isLandscapeStore, hasActiveDownloads) {
        JSONObject().apply {
            put("style", styleKey)
            put("theme", themeKey)
            put("accentHex", accentHex ?: "")
            put("pureBlack", pureBlack)
            put("progressiveBlur", effectiveProgressiveBlur)
            put("showNsfw", showNsfw)
            put("isEmbedded", true)
            put("isWideLayout", isLandscapeStore)
            put("isLandscape", isLandscapeStore)
            put("endInsetPx", safeEndDp)
            put("hasActiveDownloads", hasActiveDownloads)
            put("topInsetPx", (statusTopPx / density.density).toInt())
            put("bottomInsetPx", (safeBottomPx / density.density).toInt())
        }.toString()
    }

    val installedGamesJson = remember(games) {
        JSONArray().apply {
            games.forEach { g ->
                put(
                    JSONObject().apply {
                        put("id", g.id)
                        put("title", g.title)
                        put("vendor", g.vendor)
                        put("version", g.version)
                        put("resolutionKey", g.resolutionKey)
                        put("platform", g.platform.lowercase())
                        put("linkedJ2meId", g.linkedJ2meId ?: "")
                    }
                )
            }
        }.toString()
    }

    val configJsonRef by rememberUpdatedState(currentConfigJson)
    val installedJsonRef by rememberUpdatedState(installedGamesJson)
    val onDownloadRef by rememberUpdatedState(onDownloadStoreGame)
    val onOpenRef by rememberUpdatedState(onOpenInstalledGame)
    val onSwitchTabRef by rememberUpdatedState(onSwitchTab)
    val onConsumeInstallEventRef by rememberUpdatedState(onConsumeInstallEvent)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }
    var visualReady by remember { mutableStateOf(false) }

    val webViewAlpha by animateFloatAsState(
        targetValue = if (visualReady) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "store_webview_reveal"
    )
    val skeletonAlpha by animateFloatAsState(
        targetValue = if (visualReady) 0f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "store_skeleton_fade"
    )

    // Android Back button closes open Game Detail page / clears search inside WebView first
    BackHandler(enabled = pageReady && webViewRef != null) {
        val wv = webViewRef ?: return@BackHandler
        wv.evaluateJavascript("window.KafeMEStore ? window.KafeMEStore.handleBack() : false") { result ->
            if (result != "true") {
                onSwitchTabRef("home")
            }
        }
    }

    // Live theme/style/accent/inset sync without reloading WebView
    LaunchedEffect(pageReady, currentConfigJson) {
        if (pageReady) {
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.applyConfig($currentConfigJson);",
                null
            )
        }
    }

    // Live installed games sync (flips GET -> OPEN immediately after import)
    LaunchedEffect(pageReady, installedGamesJson) {
        if (pageReady) {
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.setInstalledGames($installedGamesJson);",
                null
            )
        }
    }

    // Live search query sync from native Liquid Glass Search orb
    LaunchedEffect(pageReady, searchQuery) {
        if (pageReady) {
            val quoted = JSONObject.quote(searchQuery)
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.setSearchQuery($quoted);",
                null
            )
        }
    }

    // Sync all active & queued download keys into Store UI so buffering spinners never drop or get stuck
    var prevSyncedDownloadKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(pageReady, activeDownloadKeys) {
        if (!pageReady) return@LaunchedEffect
        val added = activeDownloadKeys - prevSyncedDownloadKeys
        val removed = prevSyncedDownloadKeys - activeDownloadKeys
        val toStart = if (prevSyncedDownloadKeys.isEmpty()) activeDownloadKeys else added
        toStart.forEach { key ->
            val payload = JSONObject().apply {
                put("key", key)
                put("status", "downloading")
                put("title", "")
            }.toString()
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.onInstallStateChanged($payload);",
                null
            )
        }
        removed.forEach { key ->
            val payload = JSONObject().apply {
                put("key", key)
                put("status", "cancelled")
                put("title", "")
            }.toString()
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.onInstallStateChanged($payload);",
                null
            )
        }
        prevSyncedDownloadKeys = activeDownloadKeys
    }

    // Push download/install completion events straight into Store UI (consumed once so tab return won't replay)
    LaunchedEffect(pageReady, installEvent?.seq) {
        val ev = installEvent ?: return@LaunchedEffect
        if (pageReady) {
            val payload = JSONObject().apply {
                put("key", ev.key)
                put("status", ev.status)
                put("title", ev.title)
                if (ev.message != null) put("message", ev.message)
            }.toString()
            webViewRef?.evaluateJavascript(
                "window.KafeMEStore && window.KafeMEStore.onInstallStateChanged($payload);",
                null
            )
            onConsumeInstallEventRef(ev.seq)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("KafeMEBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun getThemeConfig(): String = configJsonRef

            @JavascriptInterface
            fun getInstalledGames(): String = installedJsonRef

            // Non-blocking HEAD SHA resolution so Chromium paints the skeleton immediately
            @JavascriptInterface
            fun requestLiveAssetBase() {
                scope.launch {
                    val resolved = withContext(Dispatchers.IO) {
                        fetchLiveAssetBaseFromGit()
                    }
                    val quoted = JSONObject.quote(resolved)
                    webViewRef?.evaluateJavascript(
                        "window.__kafemeLiveBaseCb && window.__kafemeLiveBaseCb($quoted);",
                        null
                    )
                }
            }

            // Kept for backward compatibility with older cached WebView pages
            @JavascriptInterface
            fun resolveLiveAssetBase(): String = ""

            @JavascriptInterface
            fun isSymbianRomInstalled(): Boolean = SymbianDeviceManager.isN95Installed(context)

            @JavascriptInterface
            fun isSymbianRomInstalledForResolution(resolutionHint: String): Boolean =
                SymbianDeviceManager.isDeviceInstalled(
                    context,
                    SymbianDeviceManager.profileForResolution(resolutionHint)
                )

            @JavascriptInterface
            fun downloadGame(payloadJson: String) {
                runCatching {
                    val obj = JSONObject(payloadJson)
                    val key = obj.optString("key")
                    val title = obj.optString("title", "J2ME Game")
                    val fileName = obj.optString("fileName", "store_game.jar")
                    val downloadUrl = obj.optString("downloadUrl")
                    val iconUrl = obj.optString("iconUrl").takeIf { it.isNotBlank() }
                    val expectedSha256 = obj.optString("expectedSha256").takeIf { it.isNotBlank() }
                    val resolutionHint = obj.optString("resolution").takeIf { it.isNotBlank() }
                    val platform = obj.optString("platform", "j2me").ifBlank { "j2me" }
                    val vendor = obj.optString("vendor", "")
                    val linkedJ2meId = obj.optString("linkedJ2meId").takeIf { it.isNotBlank() }
                    if (downloadUrl.isNotBlank()) {
                        scope.launch {
                            onDownloadRef(
                                key,
                                title,
                                fileName,
                                downloadUrl,
                                iconUrl,
                                expectedSha256,
                                resolutionHint,
                                platform,
                                vendor,
                                linkedJ2meId
                            )
                        }
                    }
                }
            }

            @JavascriptInterface
            fun openGame(idString: String) {
                val id = idString.toLongOrNull() ?: return
                scope.launch {
                    onOpenRef(id)
                }
            }

            @JavascriptInterface
            fun switchTab(tab: String) {
                scope.launch {
                    onSwitchTabRef(tab)
                }
            }

            @JavascriptInterface
            fun openExternalUrl(url: String) {
                runCatching {
                    val uri = Uri.parse(url)
                    if (uri.scheme == "https" || uri.scheme == "http") {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(storeBgColor)
            .testTag("store_webview_screen")
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .alpha(webViewAlpha),
            update = { wv -> wv.setBackgroundColor(storeBgInt) },
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(storeBgInt)
                    overScrollMode = WebView.OVER_SCROLL_NEVER
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false

                    this.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        allowFileAccess = false
                        allowContentAccess = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        setSupportZoom(false)
                        builtInZoomControls = false
                        displayZoomControls = false
                    }

                    addJavascriptInterface(bridge, "KafeMEBridge")
                    webChromeClient = WebChromeClient()

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            if (uri.host != STORE_ORIGIN_HOST) return null
                            val rawPath = uri.path?.removePrefix("/")?.takeIf { it.isNotBlank() } ?: return null
                            if (!rawPath.startsWith("store/") || rawPath.contains("..")) return null
                            return runCatching {
                                val stream = ctx.assets.open(rawPath)
                                val mime = when {
                                    rawPath.endsWith(".html", ignoreCase = true) -> "text/html"
                                    rawPath.endsWith(".css", ignoreCase = true) -> "text/css"
                                    rawPath.endsWith(".js", ignoreCase = true) -> "application/javascript"
                                    rawPath.endsWith(".json", ignoreCase = true) -> "application/json"
                                    rawPath.endsWith(".png", ignoreCase = true) -> "image/png"
                                    rawPath.endsWith(".jpg", ignoreCase = true) || rawPath.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
                                    rawPath.endsWith(".svg", ignoreCase = true) -> "image/svg+xml"
                                    else -> URLConnection.guessContentTypeFromName(rawPath) ?: "application/octet-stream"
                                }
                                WebResourceResponse(mime, "UTF-8", stream)
                            }.getOrElse {
                                WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            if (uri.host == STORE_ORIGIN_HOST) return false
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                ctx.startActivity(intent)
                            }
                            return true
                        }

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            super.onPageCommitVisible(view, url)
                            visualReady = true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            pageReady = true
                            visualReady = true
                            view?.evaluateJavascript(
                                "window.KafeMEStore && window.KafeMEStore.applyConfig($configJsonRef);",
                                null
                            )
                            view?.evaluateJavascript(
                                "window.KafeMEStore && window.KafeMEStore.setInstalledGames($installedJsonRef);",
                                null
                            )
                        }
                    }

                    webViewRef = this
                    loadUrl(STORE_ENTRY_URL)
                }
            }
        )

        // Instant frame-0 native skeleton shown while Chromium initializes the WebView process
        if (skeletonAlpha > 0.01f) {
            StoreNativeLoadingSkeleton(
                bgColor = storeBgColor,
                isDark = isDarkTheme,
                isLiquid = isLiquid,
                topInsetDp = statusTopDp.value,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(skeletonAlpha)
            )
        }
    }
}

@Composable
private fun StoreNativeLoadingSkeleton(
    bgColor: Color,
    isDark: Boolean,
    isLiquid: Boolean,
    topInsetDp: Float,
    modifier: Modifier = Modifier
) {
    val shimmerBase = if (isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.055f)
    val shimmerHighlight = if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.11f)
    val transition = rememberInfiniteTransition(label = "store_native_shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 1100f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "store_shimmer_shift"
    )
    val brush = Brush.linearGradient(
        colors = listOf(shimmerBase, shimmerHighlight, shimmerBase),
        start = Offset(shift - 240f, 0f),
        end = Offset(shift + 240f, 200f)
    )

    Column(
        modifier = modifier
            .background(bgColor)
            .padding(top = (topInsetDp + 18f).dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Editorial header skeleton (mirrors "KAFEME STORE / Store" + 2 circle action buttons)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(11.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .width(126.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(brush)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(brush)
                )
            }
        }

        // Inline search bar placeholder (shown in KafeME style only)
        if (!isLiquid) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(brush)
            )
        }

        // Featured hero banner skeleton
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(brush)
        )

        // Category pills skeleton
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(64.dp, 82.dp, 76.dp, 72.dp).forEach { w ->
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(brush)
                )
            }
        }

        // App rows skeleton
        Spacer(modifier = Modifier.height(2.dp))
        repeat(3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(brush)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.40f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(brush)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(brush)
                )
            }
        }
    }
}
