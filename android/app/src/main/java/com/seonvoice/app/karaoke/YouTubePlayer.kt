package com.seonvoice.app.karaoke

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** WebView 안의 공식 YouTube IFrame 플레이어를 조작하는 핸들 */
class YouTubeController {
    internal var webView: WebView? = null
    fun playFromStart() = js("seekPlay()")
    fun pause() = js("pausePlayer()")
    private fun js(code: String) {
        webView?.post { webView?.evaluateJavascript("try{$code}catch(e){}", null) }
    }
}

/**
 * 공식 YouTube IFrame Player API로 영상을 재생한다 (영상 다운로드·오디오 추출 없음).
 * 플레이어 시각을 JS 브리지로 받아 [clock]에 전달 → 노래방 진행 시각으로 사용.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayer(
    videoId: String,
    clock: YouTubeClock,
    controller: YouTubeController,
    onStatus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val main = remember { Handler(Looper.getMainLooper()) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = WebChromeClient()
                setBackgroundColor(0xFF000000.toInt())
                addJavascriptInterface(object {
                    @JavascriptInterface fun onTime(t: Double, state: Int) = clock.report(t, state)
                    @JavascriptInterface fun onReady() = main.post { onStatus("영상 준비됨. 재생이 '봇 확인'으로 막히면 [유튜브 앱에서 부르기]를 쓰세요.") }.let { }
                    @JavascriptInterface fun onError(code: Int) = main.post {
                        onStatus("앱 안 재생 불가 (코드 $code) — [유튜브 앱에서 부르기]를 쓰세요.")
                    }.let { }
                }, "SeonBridge")
                controller.webView = this
            }
        },
        update = { wv ->
            if (wv.tag != videoId) {
                wv.tag = videoId
                // 유튜브 임베드는 출처(Referer)가 있는 페이지에서만 재생되므로 https base URL로 로드한다
                wv.loadDataWithBaseURL(BASE_URL, html(videoId), "text/html", "utf-8", null)
            }
        },
    )
    DisposableEffect(Unit) {
        onDispose {
            controller.webView?.destroy()
            controller.webView = null
        }
    }
}

/** 유튜브 임베드 정책: 앱 WebView는 https://<패키지명> 형태의 출처(Referer)로 식별한다 */
private const val BASE_URL = "https://com.seonvoice.app"

private fun html(id: String) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000}#p{width:100%;height:100%}</style></head>
<body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player;
function onYouTubeIframeAPIReady(){
  player = new YT.Player('p', {
    videoId: '$id',
    playerVars: { playsinline: 1, rel: 0, origin: '$BASE_URL' },
    events: {
      onReady: function(){ SeonBridge.onReady(); },
      onError: function(e){ SeonBridge.onError(e.data); }
    }
  });
  setInterval(function(){
    if (player && player.getCurrentTime) SeonBridge.onTime(player.getCurrentTime() || 0, player.getPlayerState());
  }, 100);
}
function seekPlay(){ player.seekTo(0, true); player.playVideo(); }
function pausePlayer(){ player.pauseVideo(); }
</script></body></html>
""".trimIndent()
