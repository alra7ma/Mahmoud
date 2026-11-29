package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.ExtractionMethod
import com.example.data.FetchResult
import com.example.engine.CounterParser
import com.example.engine.VodafoneCounterFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

private class LiveBridge(
    private val onPinned: (selector: String, text: String, count: Int?) -> Unit
) {
    @JavascriptInterface
    fun onElementSelected(selector: String, rawText: String) {
        val count = CounterParser.extractFromPinnedText(rawText)
        onPinned(selector, rawText, count)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LivePageScreen(
    targetUrl: String,
    pinnedSelector: String,
    onExtractedFromLivePage: (count: Int, rawText: String, method: ExtractionMethod) -> Unit,
    onCounterPinned: (selector: String, sampleText: String, count: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isPinMode by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("تصفح الصفحة أو انزل للعداد أسفل الأرقام ثم اضغط «قراءة العداد» أو «تحديد بلمسة»") }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    fun injectPinMode(wv: WebView, enabled: Boolean) {
        val js = if (enabled) {
            """
            (function() {
              if (window.__vfPinHandler) document.removeEventListener('click', window.__vfPinHandler, true);
              function buildCssPath(el) {
                if (!el || el.nodeType !== 1) return '';
                if (el.id && /^[A-Za-z][\w\-]*$/.test(el.id)) return '#' + el.id;
                var parts = [];
                var cur = el;
                while (cur && cur.nodeType === 1 && cur.tagName.toLowerCase() !== 'html') {
                  var tag = cur.tagName.toLowerCase();
                  if (cur.id && /^[A-Za-z][\w\-]*$/.test(cur.id)) {
                    parts.unshift('#' + cur.id);
                    break;
                  }
                  var sib = cur;
                  var nth = 1;
                  while ((sib = sib.previousElementSibling)) {
                    if (sib.tagName.toLowerCase() === tag) nth++;
                  }
                  parts.unshift(tag + ':nth-of-type(' + nth + ')');
                  cur = cur.parentElement;
                }
                return parts.join(' > ');
              }
              window.__vfPinHandler = function(e) {
                e.preventDefault();
                e.stopPropagation();
                var el = e.target;
                if (!el) return false;
                if (window.__vfLastHighlighted) window.__vfLastHighlighted.style.outline = '';
                el.style.outline = '3px solid #00E676';
                el.style.backgroundColor = 'rgba(0, 230, 118, 0.16)';
                window.__vfLastHighlighted = el;
                var sel = buildCssPath(el);
                var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                if (window.VodafonePinBridge) {
                  window.VodafonePinBridge.onElementSelected(sel, txt);
                }
                return false;
              };
              document.addEventListener('click', window.__vfPinHandler, true);
            })();
            """.trimIndent()
        } else {
            """
            (function() {
              if (window.__vfPinHandler) {
                document.removeEventListener('click', window.__vfPinHandler, true);
                window.__vfPinHandler = null;
              }
            })();
            """.trimIndent()
        }
        wv.evaluateJavascript(js, null)
    }

    fun scanNowFromLiveWebView() {
        val wv = webViewRef ?: return
        statusBanner = "جاري قراءة العداد أسفل الأرقام…"
        wv.evaluateJavascript(VodafoneCounterFetcher.buildExtractionJs(pinnedSelector)) { rawJson ->
            val parsed = runCatching {
                VodafoneCounterFetcher.parseExtractionPayload(rawJson.orEmpty(), pinnedSelector)
            }.getOrNull()

            if (parsed is FetchResult.Success) {
                statusBanner = "تم رصد العداد: ${parsed.count} (${parsed.rawText})"
                onExtractedFromLivePage(parsed.count, parsed.rawText, parsed.method)
                // Highlight and scroll near bottom counter
                val escaped = JSONObject.quote(parsed.rawText)
                wv.evaluateJavascript(
                    """
                    (function(){
                      var targetTxt = $escaped;
                      var els = document.querySelectorAll('div,span,p,a,li,label,strong,small');
                      for (var i = 0; i < els.length; i++) {
                        var t = (els[i].innerText || '').replace(/\s+/g, ' ').trim();
                        if (t === targetTxt) {
                          els[i].style.outline = '3px solid #FF3B4E';
                          els[i].scrollIntoView({ behavior: 'smooth', block: 'center' });
                          break;
                        }
                      }
                    })();
                    """.trimIndent(),
                    null
                )
            } else {
                statusBanner = "لم يظهر العداد بعد — انزل أسفل الأرقام أو فعّل «تحديد بلمسة» واضغط على العداد."
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { scanNowFromLiveWebView() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("live_scan_counter_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("قراءة العداد الآن", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            isPinMode = !isPinMode
                            webViewRef?.let { injectPinMode(it, isPinMode) }
                            statusBanner = if (isPinMode) {
                                "وضع التحديد نشط: المس نص العداد أسفل الأرقام لتثبيته"
                            } else {
                                "تم إيقاف وضع التحديد اليدوي"
                            }
                        },
                        colors = if (isPinMode) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("live_pin_mode_button")
                    ) {
                        Icon(
                            imageVector = if (isPinMode) Icons.Default.Close else Icons.Default.TouchApp,
                            contentDescription = stringResource(R.string.cd_pin_counter),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPinMode) "إنهاء التحديد" else "تحديد بلمسة", maxLines = 1)
                    }

                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh_now)
                        )
                    }
                }

                Text(
                    text = statusBanner,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isPinMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val wv = WebView(ctx)
                    wv.apply {
                        CookieManager.getInstance().apply {
                            setAcceptCookie(true)
                            setAcceptThirdPartyCookies(wv, true)
                        }
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                        }
                        addJavascriptInterface(
                            LiveBridge { sel, raw, count ->
                                scope.launch(Dispatchers.Main) {
                                    isPinMode = false
                                    injectPinMode(this@apply, false)
                                    statusBanner = if (count != null) {
                                        "تم تثبيت العداد: $count ($raw)"
                                    } else {
                                        "تم حفظ العنصر: $raw (لم يُعثر على رقم واضح بداخله)"
                                    }
                                    onCounterPinned(sel, raw, count)
                                }
                            },
                            "VodafonePinBridge"
                        )
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                view?.evaluateJavascript(VodafoneCounterFetcher.XHR_INTERCEPTOR_JS, null)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(VodafoneCounterFetcher.XHR_INTERCEPTOR_JS, null)
                                if (isPinMode && view != null) {
                                    injectPinMode(view, true)
                                }
                            }
                        }
                        loadUrl(targetUrl)
                        webViewRef = this
                    }
                },
                update = { wv ->
                    if (wv.url != targetUrl && wv.originalUrl != targetUrl && targetUrl.isNotBlank()) {
                        wv.loadUrl(targetUrl)
                    }
                }
            )
        }
    }
}
