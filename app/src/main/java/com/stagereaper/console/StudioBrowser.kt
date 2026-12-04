package com.stagereaper.console

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Extensões que o navegador do Estúdio intercepta como download. */
private val STUDIO_DOWNLOAD_EXTENSIONS = setOf(
    "gp", "gp3", "gp4", "gp5", "gpx", "mid", "midi", "musicxml", "mxl", "xml", "cho", "chordpro", "crd", "pro", "txt"
)
private const val STUDIO_DOWNLOAD_MAX_BYTES = 20L * 1024L * 1024L

/** Pesquisa já preenchida com música + artista do Setlist. */
fun studioSearchUrl(title: String, artist: String, kind: String): String {
    val q = listOf(title, artist, kind).filter { it.isNotBlank() }.joinToString(" ")
    return "https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8")
}

/**
 * v7.0 Estúdio — navegador interno enxuto (Etapa 7.3): só baixa arquivos que o próprio site oferece
 * (.gp/.mid/.musicxml/ChordPro) e captura o texto que o músico selecionar (ou a página visível) como cifra.
 * Nenhuma extração automática de tablaturas de páginas (scraping).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudioBrowserDialog(
    songTitle: String,
    songArtist: String,
    onDownloaded: (bytes: ByteArray, fileName: String) -> Unit,
    onCapturedText: (String) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var address by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf<String?>(null) }
    val searches = listOf(
        "Guitar Pro" to "guitar pro tab gp",
        "MIDI" to "midi",
        "Cifra" to "cifra"
    )

    fun download(url: String, userAgent: String?, contentDisposition: String?, mime: String?) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            onMessage("Este site gera o arquivo dentro da página (blob): baixe pelo navegador do aparelho e importe pelo Estúdio.")
            return
        }
        val name = URLUtil.guessFileName(url, contentDisposition, mime)
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in STUDIO_DOWNLOAD_EXTENSIONS && mime?.contains("midi") != true) {
            onMessage("Arquivo \"$name\" não é partitura, MIDI ou cifra.")
            return
        }
        downloading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        userAgent?.let { setRequestProperty("User-Agent", it) }
                        CookieManager.getInstance().getCookie(url)?.let { setRequestProperty("Cookie", it) }
                    }
                    conn.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            check(total <= STUDIO_DOWNLOAD_MAX_BYTES) { "Arquivo grande demais (máx. 20 MB)" }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
            }
            downloading = false
            result.onSuccess { onDownloaded(it, if (ext in STUDIO_DOWNLOAD_EXTENSIONS) name else "$name.mid") }
                .onFailure { onMessage("Falha no download: ${it.message ?: "erro"}") }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = BgDark, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().background(CardDark).padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar página", tint = TextPrimary,
                        modifier = Modifier.clip(CircleShape).clickable {
                            if (webView?.canGoBack() == true) webView?.goBack()
                        }.padding(8.dp).size(22.dp)
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            val text = address.trim()
                            val url = if (text.startsWith("http://") || text.startsWith("https://")) text
                            else if (text.contains('.') && !text.contains(' ')) "https://$text"
                            else "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
                            webView?.loadUrl(url)
                        }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan, unfocusedBorderColor = BorderSubtle, cursorColor = AccentCyan
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                    Icon(
                        Icons.Default.ContentPaste, contentDescription = "Capturar cifra", tint = AccentCyan,
                        modifier = Modifier.clip(CircleShape).clickable {
                            webView?.evaluateJavascript(
                                "(function(){var s=window.getSelection?window.getSelection().toString():'';" +
                                    "if(s&&s.trim().length>0)return s;var p=document.querySelector('pre');" +
                                    "if(p&&p.innerText.trim().length>40)return p.innerText;" +
                                    "return document.body?document.body.innerText:'';})()"
                            ) { raw ->
                                val text = runCatching { JSONArray("[$raw]").getString(0) }.getOrDefault("")
                                if (text.isBlank()) onMessage("Nada para capturar: selecione o texto da cifra na página.")
                                else captured = text.take(60_000)
                            }
                        }.padding(8.dp).size(22.dp)
                    )
                    Icon(
                        Icons.Default.Close, contentDescription = "Fechar navegador", tint = TextSecondary,
                        modifier = Modifier.clip(CircleShape).clickable(onClick = onDismiss).padding(8.dp).size(22.dp)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    searches.forEach { (label, kind) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(stageShape(10.dp)).background(CardDark)
                                .clickable { webView?.loadUrl(studioSearchUrl(songTitle, songArtist, kind)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (progress in 0.01f..0.99f || downloading) {
                    LinearProgressIndicator(
                        progress = { if (downloading) 0.5f else progress },
                        color = if (downloading) AccentGreen else AccentCyan,
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                CookieManager.getInstance().setAcceptCookie(true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        address = url.orEmpty()
                                    }
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val url = request?.url ?: return false
                                        val scheme = url.scheme.orEmpty()
                                        return scheme != "http" && scheme != "https"   // nada de intents externos
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress / 100f
                                    }
                                }
                                setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                                    download(url, userAgent, contentDisposition, mimetype)
                                }
                                loadUrl(studioSearchUrl(songTitle, songArtist, "guitar pro tab gp"))
                                webView = this
                            }
                        },
                        onRelease = { it.stopLoading(); it.destroy() }
                    )
                }
                Text(
                    "Toque num link de download .gp/.mid/.musicxml para importar. Para cifra, selecione o texto e toque no ícone de captura.",
                    color = TextSecondary, fontSize = 10.sp,
                    modifier = Modifier.fillMaxWidth().background(CardDark).padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }

    captured?.let { text ->
        Dialog(onDismissRequest = { captured = null }) {
            Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Capturar como cifra?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text.lines().take(40).joinToString("\n"),
                        color = TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                        maxLines = 40, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { captured = null }) { Text("Cancelar", color = TextSecondary) }
                        TextButton(onClick = {
                            captured = null
                            onCapturedText(text)
                        }) { Text("Salvar cifra", color = AccentCyan, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
