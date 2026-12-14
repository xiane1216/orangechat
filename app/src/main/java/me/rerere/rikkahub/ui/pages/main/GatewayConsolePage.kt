/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 网关控制台登录信息：存在这台手机本地，每台手机各自登录。 */
private object GwConsoleStore {
    private const val PREF = "gw_console"
    fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun url(ctx: Context) = prefs(ctx).getString("url", "") ?: ""
    fun admin(ctx: Context) = prefs(ctx).getString("admin", "") ?: ""
    fun chat(ctx: Context) = prefs(ctx).getString("chat", "") ?: ""
    fun loggedIn(ctx: Context) = url(ctx).isNotBlank() && admin(ctx).isNotBlank()
    fun save(ctx: Context, url: String, admin: String, chat: String) =
        prefs(ctx).edit().putString("url", url).putString("admin", admin).putString("chat", chat).apply()
    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()
}

private fun originOf(url: String): String = try {
    val u = URL(url)
    if (u.port == -1) "${u.protocol}://${u.host}" else "${u.protocol}://${u.host}:${u.port}"
} catch (e: Exception) {
    url.substringBefore("/console").trimEnd('/')
}

private fun normalizeUrl(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return s
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
    if (!s.trimEnd('/').endsWith("/console")) s = s.trimEnd('/') + "/console"
    return s
}

/** 用 /admin/status 验 Admin Key。返回 null 表示通过，否则是错误提示。 */
private suspend fun checkLogin(url: String, admin: String): String? = withContext(Dispatchers.IO) {
    try {
        val api = originOf(url) + "/admin/status?key=" + URLEncoder.encode(admin, "UTF-8")
        val conn = URL(api).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        val code = conn.responseCode
        conn.disconnect()
        when {
            code in 200..299 -> null
            code == 401 || code == 403 -> "Admin Key 不对，请检查"
            code == 404 -> "地址不对，找不到网关"
            else -> "网关返回 $code，稍后再试"
        }
    } catch (e: Exception) {
        "连不上，请检查地址和网络"
    }
}

private fun jsStr(s: String) = JSONObject.quote(s)

@Composable
fun GatewayConsolePage() {
    val ctx = LocalContext.current
    var loggedIn by remember { mutableStateOf(GwConsoleStore.loggedIn(ctx)) }
    var editing by remember { mutableStateOf(false) }

    if (!loggedIn || editing) {
        GatewayLoginForm(
            initialUrl = GwConsoleStore.url(ctx).ifBlank { "" },
            initialAdmin = GwConsoleStore.admin(ctx),
            initialChat = GwConsoleStore.chat(ctx),
            onDone = { u, a, c ->
                GwConsoleStore.save(ctx, u, a, c)
                editing = false
                loggedIn = true
            },
        )
    } else {
        GatewayWebView(
            onEdit = { editing = true },
            onLogout = {
                GwConsoleStore.clear(ctx)
                loggedIn = false
            },
        )
    }
}

@Composable
private fun GatewayLoginForm(
    initialUrl: String,
    initialAdmin: String,
    initialChat: String,
    onDone: (String, String, String) -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var admin by remember { mutableStateOf(initialAdmin) }
    var chat by remember { mutableStateOf(initialChat) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
            .imePadding()
    ) {
        WxSubTopBar(title = "网关控制台")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            Text("连接网关", fontSize = 16.sp, color = WxColors.t1)
            Spacer(Modifier.height(4.dp))
            Text("保存在这台手机上，下次直接打开。", fontSize = 11.sp, color = WxColors.t3)
            Spacer(Modifier.height(14.dp))
            GwField("控制台地址", url, "https://…/console", false) { url = it; error = null }
            GwField("Admin Key", admin, "ADMIN_SECRET", true) { admin = it; error = null }
            GwField("Gateway Key", chat, "GATEWAY_KEY（对话测试用）", true) { chat = it; error = null }
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(if (busy) WxColors.t3 else WxColors.t1)
                    .clickable(enabled = !busy) {
                        val u = normalizeUrl(url)
                        val a = admin.trim()
                        val c = chat.trim()
                        if (u.isBlank()) { error = "请填控制台地址"; return@clickable }
                        if (a.isBlank()) { error = "请填 Admin Key"; return@clickable }
                        busy = true
                        scope.launch {
                            val err = checkLogin(u, a)
                            busy = false
                            if (err == null) onDone(u, a, c) else error = err
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "连接中…" else "连接", fontSize = 13.sp, color = WxColors.pageBackground)
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 11.sp, color = Color(0xFFCC4444))
            }
        }
    }
}

@Composable
private fun GwField(label: String, value: String, hint: String, secret: Boolean, onChange: (String) -> Unit) {
    Text(label, fontSize = 11.sp, color = WxColors.t2, modifier = Modifier.padding(top = 12.dp, bottom = 5.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .wxCard(WxColors.card, WxColors.cardBorder, corner = 8.dp)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, fontSize = 12.sp, color = WxColors.t3)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 12.sp, color = WxColors.t1),
            cursorBrush = SolidColor(WxColors.t1),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GatewayWebView(onEdit: () -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val url = remember { GwConsoleStore.url(ctx) }
    val admin = remember { GwConsoleStore.admin(ctx) }
    val chat = remember { GwConsoleStore.chat(ctx) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var menu by remember { mutableStateOf(false) }

    // 页面加载完把 key 填进控制台自己的存储，再让它重新初始化（关掉它弹出的设置框）
    val inject = remember {
        "(function(){try{" +
            "sessionStorage.setItem('gw_url'," + jsStr(originOf(url)) + ");" +
            "sessionStorage.setItem('gw_key'," + jsStr(admin) + ");" +
            "sessionStorage.setItem('gw_chatkey'," + jsStr(chat) + ");" +
            "var d=document.getElementById('settingsDlg');if(d&&d.open){d.close();}" +
            "if(typeof init==='function'){init();}" +
            "}catch(e){}})()"
    }

    BackHandler(enabled = webView?.canGoBack() == true) { webView?.goBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
            .imePadding()
    ) {
        WxSubTopBar(title = "网关控制台") {
            LcIcon(
                id = R.drawable.ic_lc_refresh_cw, tint = WxColors.t1, size = 18.dp, contentDescription = "刷新",
                modifier = Modifier.clickable { webView?.reload() },
            )
            Box {
                LcIcon(
                    id = R.drawable.ic_lc_ellipsis, tint = WxColors.t1, size = 18.dp, contentDescription = "更多",
                    modifier = Modifier.clickable { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("在浏览器打开", fontSize = 13.sp) }, onClick = {
                        menu = false
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    })
                    DropdownMenuItem(text = { Text("修改地址和 Key", fontSize = 13.sp) }, onClick = {
                        menu = false; onEdit()
                    })
                    DropdownMenuItem(text = { Text("退出登录", fontSize = 13.sp, color = Color(0xFFCC4444)) }, onClick = {
                        menu = false; onLogout()
                    })
                }
            }
        }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, finishedUrl: String?) {
                            super.onPageFinished(view, finishedUrl)
                            if (finishedUrl?.contains("/console") == true) view.evaluateJavascript(inject, null)
                        }
                    }
                    loadUrl(url)
                    webView = this
                }
            },
            onRelease = { it.destroy() },
        )
    }
}
