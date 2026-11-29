package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.ExtractionMethod
import com.example.data.FetchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Loads the target Vodafone eShop RED numbers URL in a real WebView with JavaScript
 * enabled, waits for the dynamic SPA numbers grid & pagination counter to render,
 * and reads the total count from the counter element below the numbers (or a user-pinned element).
 */
class VodafoneCounterFetcher(private val context: Context) {

    companion object {
        private const val PAGE_TIMEOUT_MS = 28_000L
        private const val DESKTOP_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        val XHR_INTERCEPTOR_JS = """
            (function() {
              if (window.__vfMonitorInstalled) return;
              window.__vfMonitorInstalled = true;
              window.__vfApiTotals = [];

              function scanJsonForTotals(obj, depth) {
                if (!obj || typeof obj !== 'object' || depth > 5) return;
                if (Array.isArray(obj)) {
                  for (var i = 0; i < Math.min(obj.length, 5); i++) {
                    scanJsonForTotals(obj[i], depth + 1);
                  }
                  return;
                }
                var keys = Object.keys(obj);
                var candidateKeys = ['totalCount','totalElements','totalRecords','totalItems','totalNumbers','recordsTotal','total_count','total'];
                for (var k = 0; k < keys.length; k++) {
                  var key = keys[k];
                  var val = obj[key];
                  if (candidateKeys.indexOf(key) !== -1 && typeof val === 'number' && val >= 0 && val < 10000000) {
                    window.__vfApiTotals.push({ key: key, value: val });
                  }
                  if (typeof val === 'object' && val !== null) {
                    scanJsonForTotals(val, depth + 1);
                  }
                }
              }

              var origFetch = window.fetch;
              if (origFetch) {
                window.fetch = function() {
                  return origFetch.apply(this, arguments).then(function(resp) {
                    try {
                      var clone = resp.clone();
                      var ct = clone.headers.get('content-type') || '';
                      if (ct.indexOf('json') !== -1) {
                        clone.json().then(function(data) {
                          scanJsonForTotals(data, 0);
                        }).catch(function(){});
                      }
                    } catch (e) {}
                    return resp;
                  });
                };
              }

              var origOpen = XMLHttpRequest.prototype.open;
              var origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.open = function(method, url) {
                this.__vfUrl = url;
                return origOpen.apply(this, arguments);
              };
              XMLHttpRequest.prototype.send = function() {
                this.addEventListener('load', function() {
                  try {
                    var ct = this.getResponseHeader('content-type') || '';
                    if (ct.indexOf('json') !== -1 || (this.responseText && this.responseText.trim().startsWith('{'))) {
                      var parsed = JSON.parse(this.responseText);
                      scanJsonForTotals(parsed, 0);
                    }
                  } catch (e) {}
                });
                return origSend.apply(this, arguments);
              };
            })();
        """.trimIndent()

        fun buildExtractionJs(pinnedSelector: String): String {
            val escapedSelector = JSONObject.quote(pinnedSelector)
            return """
                (function() {
                  var pinnedSel = $escapedSelector;
                  var result = {
                    title: document.title || '',
                    readyState: document.readyState || '',
                    pinnedText: null,
                    hasPhoneNumbers: false,
                    candidates: [],
                    apiTotals: window.__vfApiTotals || []
                  };

                  if (pinnedSel && pinnedSel.length > 0) {
                    try {
                      var pinnedEl = document.querySelector(pinnedSel);
                      if (pinnedEl) {
                        result.pinnedText = (pinnedEl.innerText || pinnedEl.textContent || '').trim();
                      }
                    } catch (e) {}
                  }

                  var phoneRe = /(?:\+?20)?0?1[0125][\s\-]?\d{3,4}[\s\-]?\d{4}/;
                  var maxPhoneBottom = -1;
                  var allEls = document.querySelectorAll('div, span, p, a, li, label, strong, b, small, h1, h2, h3, h4, h5, button, td');

                  for (var i = 0; i < allEls.length; i++) {
                    var el = allEls[i];
                    if (el.offsetParent === null) continue;
                    var txt = (el.innerText || '').trim();
                    if (!txt || txt.length > 160) continue;
                    if (phoneRe.test(txt) && txt.length <= 25) {
                      result.hasPhoneNumbers = true;
                      var r = el.getBoundingClientRect();
                      if (r.bottom > maxPhoneBottom) maxPhoneBottom = r.bottom;
                    }
                  }

                  var seen = {};
                  var candidates = [];
                  for (var j = 0; j < allEls.length; j++) {
                    var node = allEls[j];
                    if (node.offsetParent === null) continue;
                    if (node.tagName === 'OPTION' || node.tagName === 'SELECT') continue;
                    var raw = (node.innerText || '').replace(/\s+/g, ' ').trim();
                    if (!raw || raw.length > 130 || !/[0-9\u0660-\u0669]/.test(raw)) continue;
                    if (phoneRe.test(raw) && raw.length < 24) continue;
                    if (seen[raw]) continue;
                    seen[raw] = true;

                    var rect = node.getBoundingClientRect();
                    var score = 0;

                    if (maxPhoneBottom > 0 && rect.top >= maxPhoneBottom - 40) {
                      score += 55;
                    }

                    var meta = (
                      (node.className || '') + ' ' +
                      (node.id || '') + ' ' +
                      (node.getAttribute('aria-label') || '') + ' ' +
                      (node.parentElement ? ((node.parentElement.className || '') + ' ' + (node.parentElement.id || '')) : '')
                    ).toLowerCase();

                    if (/paginat|pager|total|count|result|showing|footer|summary|counter|numbers/.test(meta)) {
                      score += 45;
                    }
                    if (/(?:showing|total|results?|numbers?|available|\bof\b|عرض|إجمالي|من\s+أصل|رقم|أرقام)/i.test(raw)) {
                      score += 40;
                    }
                    if (node.children.length <= 2) {
                      score += 15;
                    }

                    if (score > 25) {
                      candidates.push({ text: raw, score: score });
                    }
                  }

                  candidates.sort(function(a, b) { return b.score - a.score; });
                  result.candidates = candidates.slice(0, 15);
                  return JSON.stringify(result);
                })();
            """.trimIndent()
        }

        fun parseExtractionPayload(
            jsonString: String,
            pinnedSelector: String
        ): FetchResult? {
            val cleaned = jsonString.trim()
            if (cleaned.isEmpty() || cleaned == "null") return null

            val unquoted = if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                org.json.JSONTokener(cleaned).nextValue().toString()
            } else {
                cleaned
            }

            val obj = JSONObject(unquoted)
            val title = obj.optString("title", "")
            val hasPhoneNumbers = obj.optBoolean("hasPhoneNumbers", false)
            val pinnedText = obj.optString("pinnedText", "")

            if (pinnedSelector.isNotBlank() && pinnedText.isNotBlank()) {
                val pinnedCount = CounterParser.extractFromPinnedText(pinnedText)
                if (pinnedCount != null) {
                    return FetchResult.Success(
                        count = pinnedCount,
                        rawText = pinnedText,
                        method = ExtractionMethod.PINNED_SELECTOR,
                        pageTitle = title
                    )
                }
            }

            val candidatesJson = obj.optJSONArray("candidates")
            val candidates = mutableListOf<Pair<String, Int>>()
            if (candidatesJson != null) {
                for (i in 0 until candidatesJson.length()) {
                    val item = candidatesJson.optJSONObject(i) ?: continue
                    val text = item.optString("text", "")
                    val score = item.optInt("score", 0)
                    if (text.isNotBlank()) {
                        candidates.add(text to score)
                    }
                }
            }

            val bestDom = CounterParser.pickBestCandidate(candidates)
            if (bestDom != null) {
                return FetchResult.Success(
                    count = bestDom.count,
                    rawText = bestDom.rawText,
                    method = ExtractionMethod.BOTTOM_COUNTER,
                    pageTitle = title,
                    candidates = candidates.map { it.first }
                )
            }

            // Fallback to intercepted XHR/Fetch API total only if phone numbers rendered or API returned total
            val apiTotals = obj.optJSONArray("apiTotals")
            if (apiTotals != null && apiTotals.length() > 0 && hasPhoneNumbers) {
                val lastApi = apiTotals.optJSONObject(apiTotals.length() - 1)
                if (lastApi != null && lastApi.has("value")) {
                    val apiVal = lastApi.optInt("value", -1)
                    val apiKey = lastApi.optString("key", "total")
                    if (apiVal >= 0) {
                        return FetchResult.Success(
                            count = apiVal,
                            rawText = "$apiKey: $apiVal",
                            method = ExtractionMethod.XHR_TOTAL,
                            pageTitle = title,
                            candidates = candidates.map { it.first }
                        )
                    }
                }
            }

            return null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchCounter(url: String, pinnedSelector: String): FetchResult {
        val result = withTimeoutOrNull(PAGE_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                runHeadlessWebViewFetch(url, pinnedSelector)
            }
        }
        return result ?: FetchResult.Error("انتهت مهلة تحميل الصفحة (28 ثانية). تأكد من الاتصال بالإنترنت أو جرّب تحديد العداد من الصفحة المباشرة.")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun runHeadlessWebViewFetch(
        url: String,
        pinnedSelector: String
    ): FetchResult = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        var webView: WebView? = null
        var finished = false
        var pageLoaded = false
        var lastCandidates: List<String> = emptyList()
        var lastTitle = ""

        fun cleanup() {
            mainHandler.removeCallbacksAndMessages(null)
            webView?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.clearHistory()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webView = null
        }

        fun complete(res: FetchResult) {
            if (finished) return
            finished = true
            cleanup()
            if (cont.isActive) cont.resume(res)
        }

        cont.invokeOnCancellation {
            mainHandler.post { cleanup() }
        }

        try {
            val wv = WebView(context.applicationContext)
            webView = wv

            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                cacheMode = WebSettings.LOAD_DEFAULT
                userAgentString = DESKTOP_MOBILE_UA
            }

            wv.webChromeClient = WebChromeClient()

            var pollAttempts = 0
            val maxPollAttempts = 18

            fun pollDom() {
                if (finished || webView == null) return
                pollAttempts++
                wv.evaluateJavascript(buildExtractionJs(pinnedSelector)) { rawJson ->
                    if (finished) return@evaluateJavascript
                    val parsed = runCatching {
                        val cleaned = rawJson?.trim().orEmpty()
                        if (cleaned.isNotEmpty() && cleaned != "null") {
                            val unquoted = if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                                org.json.JSONTokener(cleaned).nextValue().toString()
                            } else cleaned
                            val json = JSONObject(unquoted)
                            lastTitle = json.optString("title", "")
                            val arr = json.optJSONArray("candidates")
                            if (arr != null) {
                                val list = mutableListOf<String>()
                                for (i in 0 until arr.length()) {
                                    arr.optJSONObject(i)?.optString("text")?.let { list.add(it) }
                                }
                                lastCandidates = list
                            }
                        }
                        parseExtractionPayload(rawJson.orEmpty(), pinnedSelector)
                    }.getOrNull()

                    if (parsed != null) {
                        complete(parsed)
                    } else if (pollAttempts >= maxPollAttempts) {
                        complete(
                            FetchResult.CounterNotFound(
                                pageTitle = lastTitle,
                                diagnosticText = "تم تحميل الصفحة ولم يظهر العداد أسفل الأرقام تلقائياً. افتح تبويب «الصفحة المباشرة» وحدد العداد بلمسة واحدة.",
                                candidates = lastCandidates
                            )
                        )
                    } else {
                        mainHandler.postDelayed({ pollDom() }, 750L)
                    }
                }
            }

            wv.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.evaluateJavascript(XHR_INTERCEPTOR_JS, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(XHR_INTERCEPTOR_JS, null)
                    if (!pageLoaded) {
                        pageLoaded = true
                        mainHandler.postDelayed({ pollDom() }, 1400L)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString() ?: "تعذّر الاتصال بالصفحة"
                        complete(FetchResult.Error("خطأ في تحميل الصفحة: $desc"))
                    }
                }
            }

            wv.loadUrl(url)
        } catch (t: Throwable) {
            complete(FetchResult.Error(t.localizedMessage ?: "تعذّر تهيئة متصفح المراقبة"))
        }
    }
}
