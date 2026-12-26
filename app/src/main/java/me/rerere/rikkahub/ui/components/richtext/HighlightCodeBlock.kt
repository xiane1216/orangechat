/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.richtext

import android.content.ClipData
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.FullScreen
import me.rerere.rikkahub.ui.context.LocalToaster
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.rerere.document.CsvParser
import me.rerere.document.ExcelGenerator
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.rerere.highlight.HighlightText
import me.rerere.highlight.HighlightTextColorPalette
import me.rerere.highlight.Highlighter
import me.rerere.highlight.LocalHighlighter
import me.rerere.highlight.buildHighlightText
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.Eye
import me.rerere.hugeicons.stroke.View
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.components.webview.WebView
import me.rerere.rikkahub.ui.components.webview.rememberWebViewState
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.modifier.onClick
import me.rerere.rikkahub.ui.theme.AtomOneDarkPalette
import me.rerere.rikkahub.ui.theme.AtomOneLightPalette
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.utils.base64Encode
import me.rerere.rikkahub.utils.toDp
import kotlin.time.Clock

private const val COLLAPSE_LINES = 10
private val PREVIEWABLE_LANGUAGES = setOf("html", "svg")

@Composable
fun HighlightCodeBlock(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
    completeCodeBlock: Boolean = true,
    style: TextStyle? = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
) {
    val darkMode = LocalDarkMode.current
    val colorPalette = if (darkMode) AtomOneDarkPalette else AtomOneLightPalette
    val scrollState = rememberScrollState()
    val clipboardManager = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current
    val context = LocalContext.current
    val displaySettings = LocalDisplaySettings.current
    val normalizedLanguage = remember(language) { resolveHighlightLanguage(language) }
    val canInlinePreview = completeCodeBlock && normalizedLanguage in PREVIEWABLE_LANGUAGES
    var previewMode by remember(canInlinePreview, code, normalizedLanguage) {
        mutableStateOf(canInlinePreview)
    }

    // html / svg: 写的过程中显示「他在给你做小页面」制作卡, 不刷代码;
    // 写完换成「他做的小页面」卡片 (12-26 宝宝定稿), 从流式过来的才播浮现动画, 历史消息直接显示
    val startedStreaming = remember { !completeCodeBlock }
    if (!completeCodeBlock && normalizedLanguage in PREVIEWABLE_LANGUAGES) {
        GiftMakingCard(lineCount = code.count { it == '\n' } + 1, modifier = modifier)
        return
    }
    if (canInlinePreview) {
        GiftPreviewCodeBlock(
            code = code,
            language = normalizedLanguage,
            modifier = modifier,
            animateIn = startedStreaming,
        )
        return
    }

    var isExpanded by remember(displaySettings.codeBlockAutoCollapse) {
        mutableStateOf(!displaySettings.codeBlockAutoCollapse)
    }
    val autoWrap = displaySettings.codeBlockAutoWrap
    val showLineNumbers = displaySettings.showLineNumbers

    val isExcelLanguage = remember(normalizedLanguage) {
        normalizedLanguage in setOf("csv", "excel", "xlsx")
    }

    var pendingExcelBytes by remember { mutableStateOf<ByteArray?>(null) }

    val excelDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri: Uri? ->
        val bytesToWrite = pendingExcelBytes
        uri?.let {
            scope.launch {
                try {
                    context.contentResolver.openOutputStream(it)?.use { outputStream ->
                        bytesToWrite?.let { bytes -> outputStream.write(bytes) }
                    }
                } catch (e: Exception) {
                    Log.e("HighlightCodeBlock", "Excel save failed: uri=$it, size=${bytesToWrite?.size}", e)
                } finally {
                    pendingExcelBytes = null
                }
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                try {
                    context.contentResolver.openOutputStream(it)?.use { outputStream ->
                        outputStream.write(code.toByteArray())
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    Column(
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            HighlightCodeActions(
                language = language,
                scope = scope,
                clipboardManager = clipboardManager,
                code = code,
                createDocumentLauncher = createDocumentLauncher,
                navController = navController,
                completeCodeBlock = completeCodeBlock,
                previewMode = previewMode,
                canInlinePreview = canInlinePreview,
                onTogglePreviewMode = {
                    previewMode = !previewMode
                },
                isExcelLanguage = isExcelLanguage,
                onExportExcel = if (isExcelLanguage) {
                    {
                        scope.launch {
                            try {
                                val bytes = withContext(Dispatchers.IO) {
                                    if (normalizedLanguage == "csv") {
                                        val rows = CsvParser.parse(code)
                                        ExcelGenerator.generate(rows)
                                    } else {
                                        // excel / xlsx 语言标签：带样式 JSON 格式
                                        ExcelGenerator.generateStyled(code)
                                    }
                                }
                                pendingExcelBytes = bytes
                                val ts = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                                val baseName = language.substringAfterLast("/").substringBeforeLast(".")
                                val fileName = if (baseName.isNotBlank() && baseName != language) {
                                    "$baseName.xlsx"
                                } else {
                                    "export_${ts.year}${ts.month.toString().padStart(2, '0')}${ts.day.toString().padStart(2, '0')}_${ts.hour.toString().padStart(2, '0')}${ts.minute.toString().padStart(2, '0')}${ts.second.toString().padStart(2, '0')}.xlsx"
                                }
                                excelDocumentLauncher.launch(fileName)
                            } catch (e: Exception) {
                                Log.e("HighlightCodeBlock", "Excel export failed: lang=$normalizedLanguage, codeLen=${code.length}", e)
                            }
                        }
                    }
                } else null,
            )
        }
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        ) {
            when {
                canInlinePreview && previewMode -> {
                    CodeBlockPreview(
                        code = code,
                        language = normalizedLanguage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                    )
                }
                completeCodeBlock && normalizedLanguage == "mermaid" -> {
                    Mermaid(
                        code = code,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> {
                    val textStyle = LocalTextStyle.current.merge(style)
                    val codeLines = remember(code) { code.lines() }
                    val collapsedCode = remember(codeLines) { codeLines.take(COLLAPSE_LINES).joinToString("\n") }
                    val displayCode = if (isExpanded) code else collapsedCode
                    val displayLines = remember(displayCode) { displayCode.lines() }

                    // 如果显示行号且自动换行，需要逐行渲染以保持对齐
                    when {
                        showLineNumbers && autoWrap -> {
                            CodeBlockWithLineNumbersWrapped(
                                displayLines = displayLines,
                                language = normalizedLanguage,
                                textStyle = textStyle,
                                colorPalette = colorPalette,
                            )
                        }
                        else -> {
                            CodeBlockDefault(
                                displayCode = displayCode,
                                displayLines = displayLines,
                                language = normalizedLanguage,
                                textStyle = textStyle,
                                colorPalette = colorPalette,
                                autoWrap = autoWrap,
                                showLineNumbers = showLineNumbers,
                                scrollState = scrollState,
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    // 代码折叠按钮
                    if (displaySettings.codeBlockAutoCollapse && codeLines.size > COLLAPSE_LINES) {
                        Box(
                            modifier = Modifier
                                .onClick {
                                    isExpanded = !isExpanded
                                }
                                .fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(textStyle.fontSize.toDp())
                                )
                                Text(
                                    text = if (isExpanded) {
                                        stringResource(id = R.string.code_block_collapse)
                                    } else {
                                        stringResource(id = R.string.code_block_expand)
                                    },
                                    fontSize = textStyle.fontSize,
                                    lineHeight = textStyle.lineHeight,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockWithLineNumbersWrapped(
    displayLines: List<String>,
    language: String,
    textStyle: TextStyle,
    colorPalette: HighlightTextColorPalette,
) {
    val lineNumberWidth = remember(displayLines.size) {
        displayLines.size.toString().length
    }
    SelectionContainer {
        Column {
            displayLines.forEachIndexed { index, line ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = (index + 1).toString().padStart(lineNumberWidth, ' '),
                        fontSize = textStyle.fontSize,
                        lineHeight = textStyle.lineHeight,
                        fontFamily = JetbrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        softWrap = false,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    HighlightText(
                        code = line,
                        language = language,
                        fontSize = textStyle.fontSize,
                        lineHeight = textStyle.lineHeight,
                        colors = colorPalette,
                        overflow = TextOverflow.Visible,
                        softWrap = true,
                        fontFamily = JetbrainsMono,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockDefault(
    displayCode: String,
    displayLines: List<String>,
    language: String,
    textStyle: TextStyle,
    colorPalette: HighlightTextColorPalette,
    autoWrap: Boolean,
    showLineNumbers: Boolean,
    scrollState: ScrollState,
) {
    Row(
        modifier = Modifier.then(
            if (autoWrap) {
                Modifier
            } else {
                Modifier.horizontalScroll(scrollState)
            }
        )
    ) {
        // 行号列
        if (showLineNumbers) {
            val lineNumberWidth = remember(displayLines.size) {
                displayLines.size.toString().length
            }
            Column(
                modifier = Modifier.padding(end = 8.dp)
            ) {
                displayLines.forEachIndexed { index, _ ->
                    Text(
                        text = (index + 1).toString().padStart(lineNumberWidth, ' '),
                        fontSize = textStyle.fontSize,
                        lineHeight = textStyle.lineHeight,
                        fontFamily = JetbrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        softWrap = false,
                    )
                }
            }
        }

        // 代码列
        SelectionContainer {
            HighlightText(
                code = displayCode,
                language = language,
                modifier = Modifier.animateContentSize(),
                fontSize = textStyle.fontSize,
                lineHeight = textStyle.lineHeight,
                colors = colorPalette,
                overflow = TextOverflow.Visible,
                softWrap = autoWrap,
                fontFamily = JetbrainsMono
            )
        }
    }
}

@Composable
private fun HighlightCodeActions(
    language: String,
    scope: CoroutineScope,
    clipboardManager: Clipboard,
    code: String,
    createDocumentLauncher: ManagedActivityResultLauncher<String, Uri?>,
    navController: Navigator,
    completeCodeBlock: Boolean = true,
    previewMode: Boolean = false,
    canInlinePreview: Boolean = false,
    onTogglePreviewMode: () -> Unit = {},
    isExcelLanguage: Boolean = false,
    onExportExcel: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = language,
            fontSize = 12.sp,
            lineHeight = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
                .copy(alpha = 0.5f),
        )
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconSize = 16.dp
            val iconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

            if (isExcelLanguage && onExportExcel != null) {
                Text(
                    text = "xlsx",
                    fontSize = 11.sp,
                    lineHeight = 11.sp,
                    color = iconTint,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .onClick { onExportExcel() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            Icon(
                imageVector = HugeIcons.Download04,
                contentDescription = stringResource(id = R.string.chat_page_save),
                tint = iconTint,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .onClick {
                        val fileName = if (language.contains(".") || language.contains("/")) {
                            // 语言标签是文件名或路径（如 MainActivity.kt, src/main.py）
                            language.substringAfterLast("/")
                        } else {
                            // 纯语言名，根据语言生成文件名
                            val extension = when (language.lowercase()) {
                                "kotlin" -> "kt"
                                "java" -> "java"
                                "python" -> "py"
                                "javascript" -> "js"
                                "typescript" -> "ts"
                                "cpp", "c++" -> "cpp"
                                "c" -> "c"
                                "html" -> "html"
                                "css" -> "css"
                                "xml" -> "xml"
                                "json" -> "json"
                                "yaml", "yml" -> "yml"
                                "markdown", "md" -> "md"
                                "sql" -> "sql"
                                "sh", "bash" -> "sh"
                                "svg" -> "svg"
                                "rust" -> "rs"
                                "go" -> "go"
                                "php" -> "php"
                                "ruby" -> "rb"
                                "swift" -> "swift"
                                "vue" -> "vue"
                                "csharp", "cs" -> "cs"
                                "dart" -> "dart"
                                "lua" -> "lua"
                                "perl" -> "pl"
                                "r" -> "r"
                                "scala" -> "scala"
                                "csv" -> "csv"
                                "excel", "xlsx" -> "xlsx"
                                "jsx" -> "jsx"
                                "tsx" -> "tsx"
                                else -> "txt"
                            }
                            "code_${
                                Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                            }.$extension"
                        }
                        createDocumentLauncher.launch(fileName)
                    }
                    .padding(4.dp)
                    .size(iconSize)
            )

            Icon(
                imageVector = HugeIcons.Copy01,
                contentDescription = stringResource(id = R.string.code_block_copy),
                tint = iconTint,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .onClick {
                        scope.launch {
                            clipboardManager.setClipEntry(ClipEntry(ClipData.newPlainText("code", code)))
                        }
                    }
                    .padding(4.dp)
                    .size(iconSize)
            )

            val resolvedLanguage = resolveHighlightLanguage(language)
            if (canInlinePreview) {
                Icon(
                    imageVector = if (previewMode) HugeIcons.Code else HugeIcons.View,
                    contentDescription = if (previewMode) "Code" else stringResource(id = R.string.code_block_preview),
                    tint = iconTint,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .onClick {
                            onTogglePreviewMode()
                        }
                        .padding(4.dp)
                        .size(iconSize)
                )
            }

            if (completeCodeBlock && resolvedLanguage in PREVIEWABLE_LANGUAGES) {
                Icon(
                    imageVector = HugeIcons.Eye,
                    contentDescription = stringResource(id = R.string.code_block_preview),
                    tint = iconTint,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .onClick {
                            val content = buildCodePreviewHtml(code = code, language = resolvedLanguage)
                            navController.navigate(Screen.WebView(content = content.base64Encode()))
                        }
                        .padding(4.dp)
                        .size(iconSize)
                )
            }
        }
    }
}

@Composable
private fun CodeBlockPreview(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberWebViewState(
        data = buildCodePreviewHtml(code = code, language = language),
        baseUrl = "https://rikkahub.local",
        mimeType = "text/html",
        settings = {
            builtInZoomControls = true
            displayZoomControls = false
        }
    )

    WebView(
        state = state,
        modifier = modifier.clip(RoundedCornerShape(4.dp)),
        onCreated = {
            // 内容比小窗高时不显示灰色滚动条, 也不出回弹阴影 (仍可滑动)
            it.isVerticalScrollBarEnabled = false
            it.isHorizontalScrollBarEnabled = false
            it.overScrollMode = android.view.View.OVER_SCROLL_NEVER
        },
    )
}

private fun buildCodePreviewHtml(code: String, language: String): String {
    return if (language == "svg") {
        """<!DOCTYPE html><html><body style="margin:0;display:flex;justify-content:center;align-items:center;min-height:100vh;">$code</body></html>"""
    } else {
        code
    }
}

// 从语言标签解析用于语法高亮的语言标识
// 支持文件名格式（如 MainActivity.kt, src/main.py, manifest.json）
private fun resolveHighlightLanguage(languageTag: String): String {
    // 如果包含路径分隔符，取最后一段作为文件名
    val fileName = languageTag.substringAfterLast("/")
    val extension = fileName.substringAfterLast(".", "").lowercase()

    // 如果标签本身就是语言名（没有扩展名），直接返回小写形式
if (extension.isEmpty()) {
        return languageTag.lowercase()
    }

    // 从扩展名映射到语言标识
    return when (extension) {
        "kt", "kts" -> "kotlin"
        "java" -> "java"
        "py" -> "python"
        "js", "mjs" -> "javascript"
        "ts" -> "typescript"
        "jsx" -> "jsx"
        "tsx" -> "tsx"
        "cpp", "cc", "cxx" -> "cpp"
        "c" -> "c"
        "html" -> "html"
        "css" -> "css"
        "xml" -> "xml"
        "json" -> "json"
        "yaml", "yml" -> "yaml"
        "md" -> "markdown"
        "sql" -> "sql"
        "sh" -> "bash"
        "svg" -> "svg"
        "rs" -> "rust"
        "go" -> "go"
        "php" -> "php"
        "rb" -> "ruby"
        "swift" -> "swift"
        "vue" -> "vue"
        "toml" -> "toml"
        "ini" -> "ini"
        "cs" -> "csharp"
        "dart" -> "dart"
        "lua" -> "lua"
        "pl" -> "perl"
        "scala" -> "scala"
        "csv" -> "csv"
        "xlsx" -> "xlsx"
        "gradle" -> "gradle"
        else -> {
            when (fileName.lowercase()) {
                "dockerfile" -> "dockerfile"
                "makefile" -> "makefile"
                else -> extension.ifBlank { languageTag.lowercase() }
            }
        }
    }
}

class HighlightCodeVisualTransformation(
    val language: String,
    val highlighter: Highlighter,
    val darkMode: Boolean
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val annotatedString = try {
            val colorPalette = if (darkMode) AtomOneDarkPalette else AtomOneLightPalette
            if (text.text.isEmpty()) {
                AnnotatedString("")
            } else {
                runBlocking {
                    val tokens = highlighter.highlight(text.text, language)
                    buildAnnotatedString {
                        tokens.forEach { token ->
                            buildHighlightText(token, colorPalette)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            AnnotatedString(text.text)
        }

        return TransformedText(
            text = annotatedString,
            offsetMapping = OffsetMapping.Identity
        )
    }

    companion object {
        @Composable
        fun regex() = HighlightCodeVisualTransformation(
            language = "regex",
            highlighter = LocalHighlighter.current,
            darkMode = LocalDarkMode.current,
        )
    }
}


// ===== 「他做的小页面」卡片: html / svg 代码块的预览样式 =====
// 渐变细描边 + 淡阴影的白圆角卡, 左上小蝴蝶结配淡粉小字, 右上三个细线小圆钮
// (复制 / 看代码 / 全屏), 底部一行小提示; 全屏是浮起的大圆角卡片

private val GiftSoftLightPalette = HighlightTextColorPalette(
    keyword = Color(0xFFC98593), string = Color(0xFF8FA79B), number = Color(0xFFB9956A),
    comment = Color(0xFFC7B8BB), function = Color(0xFF9A8FB5), operator = Color(0xFFA89297),
    punctuation = Color(0xFF8C7378), className = Color(0xFFB9956A), property = Color(0xFFC98593),
    boolean = Color(0xFFB9956A), variable = Color(0xFFC98593), tag = Color(0xFFC98593),
    attrName = Color(0xFFA7A07A), attrValue = Color(0xFF8FA79B), fallback = Color(0xFF8C7378),
)

private val GiftSoftDarkPalette = HighlightTextColorPalette(
    keyword = Color(0xFFE0A3AF), string = Color(0xFF9FBFAE), number = Color(0xFFD3B48A),
    comment = Color(0xFF6E6266), function = Color(0xFFB3A9CF), operator = Color(0xFFA89297),
    punctuation = Color(0xFFB8A3A8), className = Color(0xFFD3B48A), property = Color(0xFFE0A3AF),
    boolean = Color(0xFFD3B48A), variable = Color(0xFFE0A3AF), tag = Color(0xFFE0A3AF),
    attrName = Color(0xFFC2BB93), attrValue = Color(0xFF9FBFAE), fallback = Color(0xFFB8A3A8),
)

@Composable
private fun GiftPreviewCodeBlock(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
    animateIn: Boolean = false,
) {
    val dark = LocalDarkMode.current
    val clipboard = LocalClipboard.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var showCode by remember(code) { mutableStateOf(false) }
    var fullScreen by remember { mutableStateOf(false) }

    val shape = RoundedCornerShape(18.dp)
    val innerShape = RoundedCornerShape(13.dp)
    val borderBrush = if (dark) {
        Brush.linearGradient(listOf(Color(0xFF5A3E45), Color(0xFF2C2C31), Color(0xFF4A3A3F)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFF3CFD5), Color(0xFFF6EBE2), Color(0xFFE9D6DC)))
    }
    val labelColor = if (dark) Color(0xFFA5868C) else Color(0xFFB99AA0)
    val iconTint = if (dark) Color(0xFF9C8489) else Color(0xFFC2A9AE)
    val activeTint = Color(0xFFC98593)
    val activeBg = if (dark) Color(0xFF3A2A2F) else Color(0xFFF6E6E9)
    val cardBg = if (dark) Color(0xFF1E1E22) else Color.White
    val codeBg = if (dark) Color(0xFF19191C) else Color(0xFFFBF8F7)
    val footColor = if (dark) Color(0xFF7E6A6E) else Color(0xFFC9B3B7)

    // 刚写完时: 成品慢慢放大浮现
    var appeared by remember { mutableStateOf(!animateIn) }
    LaunchedEffect(Unit) { appeared = true }
    val appear by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "giftAppear",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                alpha = 0.3f + 0.7f * appear
                val sc = 0.97f + 0.03f * appear
                scaleX = sc
                scaleY = sc
            }
            .then(
                if (dark) Modifier else Modifier.shadow(
                    elevation = 8.dp,
                    shape = shape,
                    ambientColor = Color(0x1AC896A0),
                    spotColor = Color(0x22C896A0),
                )
            )
            .clip(shape)
            .background(cardBg)
            .border(0.8.dp, borderBrush, shape)
            .padding(5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GiftBowIcon(Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = "他做的小页面",
                fontSize = 10.sp,
                lineHeight = 10.sp,
                letterSpacing = 0.6.sp,
                color = labelColor,
            )
            Spacer(Modifier.weight(1f))
            GiftRoundButton(HugeIcons.Copy01, "复制", false, iconTint, activeTint, activeBg) {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("code", code)))
                }
                toaster.show("代码已复制")
            }
            GiftRoundButton(HugeIcons.Code, "看代码", showCode, iconTint, activeTint, activeBg) {
                showCode = !showCode
            }
            GiftRoundButton(HugeIcons.FullScreen, "全屏", false, iconTint, activeTint, activeBg) {
                fullScreen = true
            }
        }

        if (showCode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(innerShape)
                    .background(codeBg)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                SelectionContainer {
                    HighlightText(
                        code = code,
                        language = language,
                        colors = if (dark) GiftSoftDarkPalette else GiftSoftLightPalette,
                        fontSize = 10.5.sp,
                        lineHeight = 18.sp,
                        fontFamily = JetbrainsMono,
                        softWrap = false,
                    )
                }
            }
        } else {
            CodeBlockPreview(
                code = code,
                language = language,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(innerShape),
            )
        }

        Text(
            text = if (showCode) "再点一下看页面" else "点开它",
            fontSize = 9.5.sp,
            lineHeight = 10.sp,
            letterSpacing = 1.sp,
            color = footColor,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (showCode) Modifier.clickable { showCode = false } else Modifier)
                .padding(top = 5.dp, bottom = 1.dp),
        )
    }

    if (fullScreen) {
        GiftFullScreenDialog(
            code = code,
            language = language,
            dark = dark,
            labelColor = labelColor,
            onDismiss = { fullScreen = false },
        )
    }
}

@Composable
private fun GiftRoundButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    tint: Color,
    activeTint: Color,
    activeBg: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (active) activeBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) activeTint else tint,
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun GiftBowIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h * 0.45f
        val fill = Color(0xFFF4DDE1)
        val line = Color(0xFFD9A3AD)
        val sw = w * 0.07f
        val left = Path().apply {
            moveTo(cx, cy)
            cubicTo(w * 0.30f, h * 0.10f, w * 0.02f, h * 0.18f, w * 0.10f, h * 0.48f)
            cubicTo(w * 0.16f, h * 0.70f, w * 0.38f, h * 0.62f, cx, cy)
            close()
        }
        val right = Path().apply {
            moveTo(cx, cy)
            cubicTo(w * 0.70f, h * 0.10f, w * 0.98f, h * 0.18f, w * 0.90f, h * 0.48f)
            cubicTo(w * 0.84f, h * 0.70f, w * 0.62f, h * 0.62f, cx, cy)
            close()
        }
        drawPath(left, fill)
        drawPath(right, fill)
        val stroke = Stroke(width = sw, join = StrokeJoin.Round)
        drawPath(left, line, style = stroke)
        drawPath(right, line, style = stroke)
        drawLine(line, Offset(cx, cy), Offset(w * 0.34f, h * 0.95f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(line, Offset(cx, cy), Offset(w * 0.66f, h * 0.95f), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(line, radius = w * 0.08f, center = Offset(cx, cy))
    }
}

@Composable
private fun GiftFullScreenDialog(
    code: String,
    language: String,
    dark: Boolean,
    labelColor: Color,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 弹窗是另一棵布局树, 不和消息气泡的文字选择混在一起, 否则长按会崩
        DisableSelection {
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            val progress by animateFloatAsState(
                targetValue = if (shown) 1f else 0f,
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                label = "giftFullScreen",
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (dark) Color(0xE60A0A0C) else Color(0xEBF0E8E8))
                    .systemBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GiftBowIcon(Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "他做的小页面",
                        fontSize = 11.sp,
                        lineHeight = 11.sp,
                        letterSpacing = 0.6.sp,
                        color = labelColor,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (dark) Color(0xFF1E1E22) else Color.White)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = "关闭",
                            tint = labelColor,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 24.dp)
                        .graphicsLayer {
                            alpha = progress
                            translationY = (1f - progress) * 24.dp.toPx()
                            val scale = 0.97f + 0.03f * progress
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White)
                ) {
                    CodeBlockPreview(
                        code = code,
                        language = language,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

// 「他在给你做小页面」制作卡: 代码还在流式输出时显示, 和成品卡同一个外框
// 浮动小礼盒 + 一道淡光扫过 + 细进度线 + 已写 n 行
@Composable
private fun GiftMakingCard(
    lineCount: Int,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkMode.current
    val shape = RoundedCornerShape(18.dp)
    val innerShape = RoundedCornerShape(13.dp)
    val borderBrush = if (dark) {
        Brush.linearGradient(listOf(Color(0xFF5A3E45), Color(0xFF2C2C31), Color(0xFF4A3A3F)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFF3CFD5), Color(0xFFF6EBE2), Color(0xFFE9D6DC)))
    }
    val labelColor = if (dark) Color(0xFFA5868C) else Color(0xFFB99AA0)
    val cardBg = if (dark) Color(0xFF1E1E22) else Color.White
    val stageBg = if (dark) Color(0xFF2A2226) else Color(0xFFF7EEF0)
    val countColor = if (dark) Color(0xFF7E6A6E) else Color(0xFFC9B3B7)

    val transition = rememberInfiniteTransition(label = "giftMaking")
    val shimmer by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing)),
        label = "shimmer",
    )
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val dots by transition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "dots",
    )
    // 不知道总行数, 用渐近的进度: 越写越接近, 写完换成品卡
    val target = lineCount / (lineCount + 40f)
    val progress by animateFloatAsState(targetValue = target, animationSpec = tween(300), label = "progress")

    Column(
        modifier = modifier
            .then(
                if (dark) Modifier else Modifier.shadow(
                    elevation = 8.dp,
                    shape = shape,
                    ambientColor = Color(0x1AC896A0),
                    spotColor = Color(0x22C896A0),
                )
            )
            .clip(shape)
            .background(cardBg)
            .border(0.8.dp, borderBrush, shape)
            .padding(5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(27.dp)
                .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GiftBowIcon(Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = "他在给你做小页面",
                fontSize = 10.sp,
                lineHeight = 10.sp,
                letterSpacing = 0.6.sp,
                color = labelColor,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .clip(innerShape)
                .background(stageBg)
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    val x = shimmer * w
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (dark) 0.06f else 0.55f),
                                Color.Transparent,
                            ),
                            start = Offset(x - w * 0.3f, 0f),
                            end = Offset(x + w * 0.3f, size.height * 0.4f),
                        )
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(
                    modifier = Modifier
                        .size(width = 46.dp, height = 44.dp)
                        .graphicsLayer { translationY = -4.dp.toPx() * bob }
                ) {
                    val boxTop = size.height * 0.20f
                    drawRoundRect(
                        color = Color(0xFFECC4CA),
                        topLeft = Offset(0f, boxTop),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - boxTop),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                    )
                    val rib = size.width * 0.17f
                    drawRect(
                        color = Color(0xFFFFF6F2),
                        topLeft = Offset((size.width - rib) / 2f, boxTop),
                        size = androidx.compose.ui.geometry.Size(rib, size.height - boxTop),
                    )
                    val cx = size.width / 2f
                    val line = Color(0xFFD9A3AD)
                    val sw = 1.2.dp.toPx()
                    drawCircle(line, radius = size.width * 0.12f, center = Offset(cx - size.width * 0.12f, boxTop), style = Stroke(sw))
                    drawCircle(line, radius = size.width * 0.12f, center = Offset(cx + size.width * 0.12f, boxTop), style = Stroke(sw))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "他在给你做小页面" + "·".repeat(dots.toInt().coerceIn(0, 3)).padEnd(3, ' '),
                    fontSize = 11.sp,
                    lineHeight = 11.sp,
                    letterSpacing = 1.sp,
                    color = labelColor,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .size(width = 96.dp, height = 2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(Color(0x2EC98593))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color(0xFFE2A9B3))
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "已写 $lineCount 行",
                    fontSize = 9.5.sp,
                    lineHeight = 10.sp,
                    letterSpacing = 0.5.sp,
                    color = countColor,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
