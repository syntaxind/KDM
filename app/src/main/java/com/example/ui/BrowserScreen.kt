package com.example.ui

import android.annotation.SuppressLint
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.SideEffect
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.util.BrowserRules

private const val START_PAGE = "https://www.google.com/"

/**
 * Owns the WebView so the page, history and scroll position survive switching tabs.
 */
class BrowserSession(initialUrl: String = "") {
  var currentUrl by mutableStateOf(initialUrl)
    private set
  var videoUrl by mutableStateOf<String?>(null)
    private set
  var loading by mutableStateOf(false)
    private set
  var canGoBack by mutableStateOf(false)
    private set
  var canGoForward by mutableStateOf(false)
    private set

  /** Refreshed by the screen so callbacks never hold stale state. */
  var onDownloadRequest: (url: String, pageUrl: String?) -> Unit = { _, _ -> }

  private var webView: WebView? = null

  fun go(input: String) = webView?.loadUrl(BrowserRules.toAddress(input))
  fun home() = webView?.loadUrl(START_PAGE)
  fun reload() = webView?.reload()
  fun back() = webView?.goBack()
  fun forward() = webView?.goForward()

  /** Stops video and scripts while the browser is not on screen. */
  fun pause() {
    webView?.onPause()
  }

  fun destroy() {
    webView?.destroy()
    webView = null
  }

  @SuppressLint("SetJavaScriptEnabled")
  fun attach(context: Context): WebView {
    webView?.let { existing ->
      (existing.parent as? ViewGroup)?.removeView(existing)
      existing.onResume()
      return existing
    }
    return WebView(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      webViewClient = object : WebViewClient() {
        // Stay inside web pages; ignore app links such as intent:// or market://.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
          val scheme = request.url.scheme?.lowercase()
          return scheme != "http" && scheme != "https"
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
          loading = true
          videoUrl = null
          currentUrl = url
        }

        override fun onPageFinished(view: WebView, url: String) {
          loading = false
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
          currentUrl = url
          canGoBack = view.canGoBack()
          canGoForward = view.canGoForward()
        }

        // Runs on a background thread, so hand the result back to the UI thread.
        override fun shouldInterceptRequest(
          view: WebView,
          request: WebResourceRequest,
        ): WebResourceResponse? {
          val url = request.url.toString()
          if (BrowserRules.isDirectVideo(url)) {
            view.post { if (!BrowserRules.isBlocked(view.url)) videoUrl = url }
          }
          return null
        }
      }
      setDownloadListener { url, _, _, _, _ -> onDownloadRequest(url, this.url) }
      loadUrl(currentUrl.ifBlank { START_PAGE })
      webView = this
    }
  }

  companion object {
    // After the screen is recreated (e.g. rotation), reopen the same address.
    val Saver = Saver<BrowserSession, String>(
      save = { it.currentUrl },
      restore = { BrowserSession(it) },
    )
  }
}

@Composable
fun BrowserScreen(
  session: BrowserSession,
  onDownload: (String) -> Unit,
  onExit: () -> Unit,
) {
  val context = LocalContext.current
  val activity = LocalActivity.current
  val blockedMessage = stringResource(R.string.browser_blocked)
  val unsupportedMessage = stringResource(R.string.browser_unsupported)

  fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

  fun requestDownload(url: String, pageUrl: String?) {
    when {
      BrowserRules.isBlocked(url) || BrowserRules.isBlocked(pageUrl) -> toast(blockedMessage)
      !url.startsWith("http://", true) && !url.startsWith("https://", true) -> toast(unsupportedMessage)
      else -> onDownload(url)
    }
  }
  SideEffect { session.onDownloadRequest = ::requestDownload }

  BackHandler {
    if (session.canGoBack) session.back() else onExit()
  }

  Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
      AddressBar(session)
      if (session.loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

      AndroidView(
        // Without clipping, a WebView can paint over the whole window, hiding the address bar.
        modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
        // Use the Activity context: the localized context cannot host WebView popups.
        factory = { viewContext -> session.attach(activity ?: viewContext) },
        onRelease = { session.pause() },
      )

      session.videoUrl?.let { url ->
        Button(
          onClick = { requestDownload(url, session.currentUrl) },
          modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
          Text(stringResource(R.string.browser_download_video))
        }
      }
    }
  }
}

@Composable
private fun AddressBar(session: BrowserSession) {
  // Follows the page address, but keystrokes stay local to this composable.
  var address by remember(session.currentUrl) { mutableStateOf(session.currentUrl) }
  val focus = LocalFocusManager.current

  Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { session.back() }, enabled = session.canGoBack) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.browser_back))
    }
    IconButton(onClick = { session.forward() }, enabled = session.canGoForward) {
      Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.browser_forward))
    }
    OutlinedTextField(
      value = address,
      onValueChange = { address = it },
      placeholder = { Text(stringResource(R.string.browser_address_hint)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
      keyboardActions = KeyboardActions(
        onGo = {
          if (address.isNotBlank()) {
            focus.clearFocus()
            session.go(address)
          }
        }
      ),
      modifier = Modifier.weight(1f),
    )
    IconButton(onClick = { session.reload() }) {
      Icon(Icons.Rounded.Refresh, stringResource(R.string.browser_reload))
    }
    IconButton(onClick = { session.home() }) {
      Icon(Icons.Rounded.Home, stringResource(R.string.browser_home))
    }
  }
}
