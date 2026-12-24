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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppStyle
import com.example.data.model.EmulatorSettings
import com.example.data.model.J2meGame
import com.example.viewmodel.StoreInstallEvent
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLConnection

private const val STORE_ORIGIN_HOST = "appassets.androidplatform.net"
private const val STORE_ENTRY_URL = "https://$STORE_ORIGIN_HOST/store/index.html?embedded=1"

/**
 * Full-bleed App Store–style J2ME Store screen hosted inside an Android WebView.
 *
 * - Loads the lightweight storefront shell instantaneously from `assets/store/` over a secure
 *   intercepted HTTPS origin while fetching live `catalog.json`, icons, banners, and `.jar` ROMs
 *   directly from `KafeME/KafeME-DB` on GitHub.
 * - Dynamically synchronizes KafeME (Material 3 Expressive) vs Liquid Glass (iOS 26/27) themes,
 *   dark/light polarity, accent color, safe-area insets, Liquid Glass Search orb queries, and
 *   installed-game states without reloading the page.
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
        expectedSha256: String?
    ) -> Unit,
    onOpenInstalledGame: (Long) -> Unit,
    onSwitchTab: (String) -> Unit,
    onConsumeInstallEvent: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val statusTopPx = with(density) {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx().toInt()
    }
    val navBottomPx = with(density) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx().toInt()
    }
    // Keep generous scrollable clearance under the floating navbar (both KafeME pill & Liquid Glass capsule)
    val floatingBarOffsetPx = with(density) { 96f.let { (it * density.density).toInt() } }
    val safeBottomPx = navBottomPx + floatingBarOffsetPx

    val styleKey = if (settings.appStyle == AppStyle.LIQUID_GLASS) "liquid_glass" else "kafeme"
    val themeKey = if (isDarkTheme) "dark" else "light"
    val pureBlack = settings.effectivePureBlackBackground

    val currentConfigJson = remember(styleKey, themeKey, accentHex, pureBlack, statusTopPx, safeBottomPx) {
        JSONObject().apply {
            put("style", styleKey)
            put("theme", themeKey)
            put("accentHex", accentHex ?: "")
            put("pureBlack", pureBlack)
            put("isEmbedded", true)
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

    // Android Back button closes open Game Detail sheet / clears search inside WebView first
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

            @JavascriptInterface
            fun resolveLiveAssetBase(): String = runCatching {
                val url = java.net.URL("https://github.com/KafeME/KafeME-DB.git/info/refs?service=git-upload-pack")
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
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
                    if (downloadUrl.isNotBlank()) {
                        scope.launch {
                            onDownloadRef(key, title, fileName, downloadUrl, iconUrl, expectedSha256)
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
            .testTag("store_webview_screen")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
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

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            pageReady = true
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
    }
}
