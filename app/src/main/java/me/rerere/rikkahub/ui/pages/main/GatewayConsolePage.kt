/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import me.rerere.rikkahub.ui.theme.withUiFont
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.ui.graphics.toArgb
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
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import java.io.ByteArrayInputStream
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
            textStyle = TextStyle(fontSize = 12.sp, color = WxColors.t1).withUiFont(),
            cursorBrush = SolidColor(WxColors.t1),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 控制台换皮：配色取 rely，深浅色跟随 App；网关不改。 */
private const val GW_SKIN_CSS = """:root{--rl-bg:#F5F5F5;--rl-card:#FFFFFF;--rl-bd:#ECECEC;--rl-dv:#EFEFEF;--rl-t1:#1A1A1A;--rl-t2:#6B6B6B;--rl-t3:#A3A3A3;--rl-in:#FAFAFA;--rl-ok:#3E9B66;--rl-okbg:rgba(62,155,102,.08);--rl-bad:#C95454;--rl-badbg:rgba(201,84,84,.08)}
html.rl-dark{--rl-bg:#0C0C0C;--rl-card:#161616;--rl-bd:#1D1D1D;--rl-dv:#232323;--rl-t1:#E8E8E8;--rl-t2:#9A9A9A;--rl-t3:#5E5E5E;--rl-in:#111111;--rl-ok:#6CC08F;--rl-okbg:rgba(108,192,143,.10);--rl-bad:#E07A7A;--rl-badbg:rgba(224,122,122,.10);color-scheme:dark}
:root{--bg:var(--rl-bg);--bg2:var(--rl-in);--surface:var(--rl-card);--surface2:var(--rl-card);--surface3:var(--rl-bg);--border:var(--rl-bd);--border2:var(--rl-bd);--text:var(--rl-t1);--text2:var(--rl-t2);--muted:var(--rl-t3);--accent:var(--rl-t1);--accent-deep:var(--rl-t1);--accent2:var(--rl-t1);--green:var(--rl-ok);--red:var(--rl-bad);--shadow:none;--shadow-lg:none;--radius:12px;--radius-sm:10px;font-family:-apple-system,'PingFang SC','Noto Sans SC',sans-serif!important}
body{background:var(--rl-bg)!important;color:var(--rl-t1);font-size:13px;-webkit-tap-highlight-color:transparent}
.shell{padding:8px 10px 40px!important;max-width:none}
.topbar{display:none!important}
.nav{flex-wrap:nowrap!important;overflow-x:auto;gap:6px!important;margin:4px 0 12px!important;padding:2px 0;scrollbar-width:none}
.nav::-webkit-scrollbar{display:none}
.nav-btn{flex:none;padding:5px 12px!important;font-size:12px!important;font-weight:500!important;color:var(--rl-t2)!important;background:var(--rl-card)!important;border:.5px solid var(--rl-bd)!important;box-shadow:none!important}
.nav-btn.on{color:var(--rl-bg)!important;background:var(--rl-t1)!important;border-color:var(--rl-t1)!important}
.panel{animation:none!important}
.card{background:var(--rl-card)!important;border:.5px solid var(--rl-bd)!important;border-radius:12px!important;padding:14px!important;margin-bottom:10px!important;box-shadow:none!important}
.card h2{font-size:13px!important;font-weight:600!important;margin-bottom:10px!important;color:var(--rl-t1)!important}
.card h2 .badge,.tag{font-size:10px!important;font-weight:400!important;padding:1px 7px!important;color:var(--rl-t2)!important;background:var(--rl-bg)!important;border:.5px solid var(--rl-bd)!important}
.tag.green{color:var(--rl-ok)!important;background:var(--rl-okbg)!important;border-color:transparent!important}
.tag.red{color:var(--rl-bad)!important;background:var(--rl-badbg)!important;border-color:transparent!important}
.muted{font-size:11.5px!important;color:var(--rl-t3)!important;line-height:1.6}
.mono{font-size:11.5px!important;color:var(--rl-t2)!important}
.stat-grid{gap:8px!important}
.stat{background:var(--rl-bg)!important;border:0!important;border-radius:10px!important;padding:10px 12px!important}
.stat-label{font-size:10.5px!important;color:var(--rl-t3)!important;letter-spacing:0!important}
.stat-value{font-size:14px!important;font-weight:600!important;margin-top:3px!important;word-break:break-all;line-height:1.35}
.btn{padding:6px 14px!important;font-size:12px!important;font-weight:500!important;background:transparent!important;color:var(--rl-t1)!important;border:.5px solid var(--rl-bd)!important;box-shadow:none!important}
.btn.primary{background:var(--rl-t1)!important;color:var(--rl-bg)!important;border-color:var(--rl-t1)!important}
.btn.sm{padding:5px 12px!important;font-size:12px!important}
.field label{font-size:11px!important;color:var(--rl-t2)!important}
.field input,.field textarea,.field select{padding:8px 10px!important;font-size:12px!important;border:.5px solid var(--rl-bd)!important;border-radius:8px!important;background:var(--rl-in)!important;color:var(--rl-t1)!important;box-shadow:none!important}
.chat-box,.preview-box,.xray-item{background:var(--rl-in)!important;border:.5px solid var(--rl-bd)!important;border-radius:10px!important}
.chat-msg{border-bottom:.5px solid var(--rl-dv)!important}
.chat-msg .content{font-size:12.5px!important}
.chat-msg.assistant .content{color:var(--rl-t2)!important}
.wk-now{font-size:13px!important;font-weight:600!important}
.spin{border-color:var(--rl-bd)!important;border-top-color:var(--rl-t1)!important}
a{color:var(--rl-t1)!important;text-decoration:underline;text-decoration-color:var(--rl-bd)}
dialog{background:var(--rl-card)!important;color:var(--rl-t1)!important;border-radius:14px!important}
.fold-arrow{font-size:0!important;width:16px;height:16px;padding:0!important;margin-left:auto;background:var(--rl-t3)!important;border-radius:0!important;-webkit-mask:url("data:image/svg+xml,%3Csvg%0A%20%20xmlns%3D%22http%3A//www.w3.org/2000/svg%22%0A%20%20width%3D%2224%22%0A%20%20height%3D%2224%22%0A%20%20viewBox%3D%220%200%2024%2024%22%0A%20%20fill%3D%22none%22%0A%20%20stroke%3D%22%23000%22%0A%20%20stroke-width%3D%222%22%0A%20%20stroke-linecap%3D%22round%22%0A%20%20stroke-linejoin%3D%22round%22%0A%3E%0A%20%20%3Cpath%20d%3D%22m6%209%206%206%206-6%22%20/%3E%0A%3C/svg%3E") center/16px 16px no-repeat;mask:url("data:image/svg+xml,%3Csvg%0A%20%20xmlns%3D%22http%3A//www.w3.org/2000/svg%22%0A%20%20width%3D%2224%22%0A%20%20height%3D%2224%22%0A%20%20viewBox%3D%220%200%2024%2024%22%0A%20%20fill%3D%22none%22%0A%20%20stroke%3D%22%23000%22%0A%20%20stroke-width%3D%222%22%0A%20%20stroke-linecap%3D%22round%22%0A%20%20stroke-linejoin%3D%22round%22%0A%3E%0A%20%20%3Cpath%20d%3D%22m6%209%206%206%206-6%22%20/%3E%0A%3C/svg%3E") center/16px 16px no-repeat;transition:transform .2s}
#p-memory>.card:not(.fold) .fold-arrow{transform:rotate(180deg)}
#p-memory>.card.fold{padding:12px 14px!important}
#p-memory>.card.fold>h2{margin-bottom:0!important}"""

/** 去掉导航和标题里的 emoji，空徽标隐藏；之后动态渲染的也处理。 */
private const val GW_CLEAN_JS = """(function(){try{
var re=/[\u{1F000}-\u{1FAFF}\u{2600}-\u{27BF}\u{2B00}-\u{2BFF}\u{FE0F}\u{200D}\u{1F3FB}-\u{1F3FF}]/gu;
function clean(root){root.querySelectorAll('.nav-btn,.card h2,dialog h3,title').forEach(function(el){var w=document.createTreeWalker(el,NodeFilter.SHOW_TEXT);var n;while(n=w.nextNode()){var t=n.nodeValue.replace(re,'');if(t!==n.nodeValue)n.nodeValue=t.replace(/^\s+/,'');}});root.querySelectorAll('.badge').forEach(function(b){if(!b.textContent.trim())b.style.display='none';});}
clean(document);
if(!window.__rlObs&&document.body){window.__rlObs=new MutationObserver(function(){clean(document)});window.__rlObs.observe(document.body,{childList:true,subtree:true});}
}catch(e){}})();"""

/** 在页面画出来之前就放好样式和 key，页面第一次画出来就是新样式，不闪。 */
private fun gwHeadInject(dark: Boolean, origin: String, admin: String, chat: String): String =
    "<style id=\"rl-skin\">" + GW_SKIN_CSS + "</style><script>(function(){try{" +
        (if (dark) "document.documentElement.classList.add('rl-dark');" else "") +
        "sessionStorage.setItem('gw_url'," + jsStr(origin) + ");" +
        "sessionStorage.setItem('gw_key'," + jsStr(admin) + ");" +
        "sessionStorage.setItem('gw_chatkey'," + jsStr(chat) + ");" +
        "}catch(e){}})();</script>"

private fun gwFetchPatched(url: String, head: String): WebResourceResponse? = try {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10000
    conn.readTimeout = 15000
    conn.setRequestProperty("Cache-Control", "no-cache")
    if (conn.responseCode !in 200..299) {
        conn.disconnect(); null
    } else {
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        // 放在 </head> 前：排在网页自己的样式后面，才能盖住它
        val hi = html.indexOf("</head>")
        val withHead = if (hi >= 0) html.substring(0, hi) + head + html.substring(hi) else head + html
        val bi = withHead.lastIndexOf("</body>")
        val tail = "<script>" + GW_CLEAN_JS + "</script>"
        val out = if (bi >= 0) withHead.substring(0, bi) + tail + withHead.substring(bi) else withHead + tail
        WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(out.toByteArray(Charsets.UTF_8)))
    }
} catch (e: Exception) {
    null
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GatewayWebView(onEdit: () -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val dark = LocalDarkMode.current
    val bg = WxColors.pageBackground
    val url = remember { GwConsoleStore.url(ctx) }
    val admin = remember { GwConsoleStore.admin(ctx) }
    val chat = remember { GwConsoleStore.chat(ctx) }
    val origin = remember { originOf(url) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var menu by remember { mutableStateOf(false) }

    // 兜底：万一没能在加载时改写页面，加载完再补一次（只在没生效时才动）
    fun fallback(d: Boolean) =
        "(function(){try{if(!document.getElementById('rl-skin')){" +
            "var st=document.createElement('style');st.id='rl-skin';st.textContent=" + jsStr(GW_SKIN_CSS) + ";document.head.appendChild(st);" +
            "sessionStorage.setItem('gw_url'," + jsStr(origin) + ");" +
            "sessionStorage.setItem('gw_key'," + jsStr(admin) + ");" +
            "sessionStorage.setItem('gw_chatkey'," + jsStr(chat) + ");" +
            "var dl=document.getElementById('settingsDlg');if(dl&&dl.open){dl.close();}" +
            "if(typeof init==='function'){init();}" +
            GW_CLEAN_JS +
            "}document.documentElement.classList.toggle('rl-dark'," + d + ");}catch(e){}})()"

    BackHandler(enabled = webView?.canGoBack() == true) { webView?.goBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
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
                    setBackgroundColor(bg.toArgb())
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.textZoom = 100
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val u = request.url
                            if (request.method == "GET" && request.isForMainFrame &&
                                (u.path ?: "").trimEnd('/').endsWith("/console")
                            ) {
                                return gwFetchPatched(u.toString(), gwHeadInject(dark, origin, admin, chat))
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView, finishedUrl: String?) {
                            super.onPageFinished(view, finishedUrl)
                            if (finishedUrl?.contains("/console") == true) view.evaluateJavascript(fallback(dark), null)
                        }
                    }
                    loadUrl(url)
                    webView = this
                }
            },
            update = { v ->
                v.setBackgroundColor(bg.toArgb())
                v.evaluateJavascript("document.documentElement.classList.toggle('rl-dark',$dark)", null)
            },
            onRelease = { it.destroy() },
        )
    }
}
