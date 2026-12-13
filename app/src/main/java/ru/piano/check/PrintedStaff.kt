package ru.piano.check

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import android.view.View
import androidx.compose.ui.Alignment
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun ScoreNavigation(pages: List<IntRange>, page: Int, playing: Boolean, tiny: Boolean, go: (Int) -> Unit) {
    var menu by remember(playing) { mutableStateOf(false) }
    val range = pages[page]
    val title = if (range.first == range.last) "${range.first}" else "${range.first}–${range.last}"
    if (playing) {
        Text(if (tiny) title else "Такты $title", color = Muted, modifier = Modifier.padding(end = 12.dp))
        return
    }
    if (!tiny) IconButton(onClick = { go(page - 1) }, enabled = page > 0) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Предыдущие такты")
    }
    Box {
        TextButton(onClick = { menu = true }) { Text(title) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            pages.forEachIndexed { index, bars ->
                DropdownMenuItem(text = {
                    Text(if (bars.first == bars.last) "Такт ${bars.first}" else "Такты ${bars.first}–${bars.last}",
                        color = if (index == page) Accent else Ink)
                }, onClick = { menu = false; go(index) })
            }
        }
    }
    if (!tiny) IconButton(onClick = { go(page + 1) }, enabled = page < pages.lastIndex) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Следующие такты")
    }
}

private const val ORIGIN = "https://appassets.androidplatform.net/"

@SuppressLint("SetJavaScriptEnabled")
private class ScoreView(context: Context, onStatus: (Boolean) -> Unit, select: (Int) -> Unit) : WebView(context) {
    private var revision = 0
    private var engraving = ""
    private var loaded = false
    private var latest = ""
    private var released = false

    init {
        settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            textZoom = 100
        }
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        addJavascriptInterface(object {
            @JavascriptInterface fun ready(id: Int) = dispatch { if (id == revision) onStatus(true) }
            @JavascriptInterface fun failed(reason: String, id: Int) = dispatch {
                if (id != revision) return@dispatch
                Log.e("PrintedStaff", reason)
                onStatus(false)
            }
            @JavascriptInterface fun select(bar: Int) = dispatch { select.invoke(bar) }
        }, "Piano")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val path = request.url.toString().removePrefix(ORIGIN)
                val mime = when (path) {
                    "index.html" -> "text/html"
                    "score.js", "opensheetmusicdisplay.min.js" -> "application/javascript"
                    else -> return WebResourceResponse("text/plain", "UTF-8", null)
                }
                return WebResourceResponse(mime, "UTF-8", context.assets.open("osmd/$path"))
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (released || loaded) return
                loaded = true
                if (engraving.isNotEmpty()) evaluateJavascript("engrave($engraving, $revision)", null)
                if (latest.isNotEmpty()) evaluateJavascript(latest, null)
            }
        }
        loadUrl(ORIGIN + "index.html")
    }

    private fun dispatch(block: () -> Unit) {
        post { if (!released) block() }
    }

    fun show(layout: String, frame: String) {
        if (layout != engraving) {
            engraving = layout
            revision++
            latest = ""
            if (loaded) evaluateJavascript("engrave($engraving, $revision)", null)
        }
        if (latest == frame) return
        latest = frame
        if (loaded) evaluateJavascript(frame, null)
    }

    fun release() {
        released = true
        stopLoading()
        removeJavascriptInterface("Piano")
        destroy()
    }
}

internal data class ScoreOverlay(
    val beat: Int? = null,
    val hand: Hand = Hand.BOTH,
    val selection: IntRange? = null,
    val focus: Int? = null,
    val feedback: Feedback = Feedback(),
    val hidden: Set<Int> = emptySet(),
    val captions: Map<Int, String> = emptyMap(),
    val reserveCaptions: Boolean = false
)

// Позиции в кадре считаются от начала такта, в тех же единицах, что и MusicXML.
private fun PrintedScore.frame(s: ScoreOverlay, range: IntRange, selectable: Boolean): String {
    val marks = s.feedback.marks.entries.associate { (tone, mark) -> (tone.beat to tone.key) to mark }
    val rows = JSONArray()
    for (bar in range) {
        val measure = bars[bar - 1]
        val start = start(bar)
        val active = s.beat?.takeIf { it in start until start + measure.slots }
        val tint = when {
            s.focus == bar -> "review"
            active != null -> "playing"
            s.selection == null -> ""
            bar !in s.selection -> "outside"
            else -> "selected"
        }
        val colors = JSONObject()
        val captions = JSONObject()
        val sounding = JSONArray()
        for (head in measure.heads) {
            val q = start + head.offset
            val mark = marks[q to head.key] ?: if (head.tied) {
                s.feedback.marks.entries.firstOrNull { (tone, _) ->
                    tone.key == head.key && q in tone.beat until tone.beat + tone.length
                }?.value
            } else null
            val id = head.offset * 128 + head.key
            if (q in s.hidden) {
                colors.put(id.toString(), "hidden")
                continue
            }
            s.captions[q]?.let { captions.put(head.offset.toString(), it) }
            if (tint == "outside" || s.hand != Hand.BOTH && head.hand != s.hand) continue
            if (mark != null) colors.put(id.toString(), mark.name)
            if (active != null && active in q until q + head.length) sounding.put(id)
        }
        val row = JSONObject().put("tint", tint).put("extra", bar in s.feedback.extraBars)
            .put("marks", colors).put("sounding", sounding).put("captions", captions).put("cursor", active?.minus(start))
        if (selectable) row.put("notes", JSONArray(measure.heads.map { it.label }))
        rows.put(row)
    }
    val data = JSONObject().put("source", bars[range.first - 1].source).put("first", range.first)
        .put("bars", rows).put("selectable", selectable).put("hand", s.hand.name)
    data.put("reserveCaptions", s.reserveCaptions)
    return "display($data)"
}

@Composable
internal fun PrintedStaff(score: PrintedScore, overlay: ScoreOverlay, pages: List<IntRange>, page: Int,
                          modifier: Modifier, select: ((Int) -> Unit)? = null,
                          rowSize: Int? = null, covered: Boolean = false, ready: (Boolean) -> Unit = {}) {
    val onTap by rememberUpdatedState<(Int) -> Unit> { bar ->
        if (bar in pages[page]) select?.invoke(bar)
    }
    val onReady by rememberUpdatedState(ready)
    var attempt by remember { mutableIntStateOf(0) }
    val layout = remember(score, pages, rowSize) {
        val starts = pages.flatMap { range ->
            (range step (rowSize ?: range.count())).map { score.bars[it - 1].source }
        }.distinct()
        val count = score.sourceBars.sumOf { it.heads.size }
        "${JSONObject.quote(score.xml)}, $starts, $count, ${score.units}"
    }
    val frame = remember(score, overlay, pages[page], select != null) {
        score.frame(overlay, pages[page], select != null)
    }
    Box(modifier.background(Color.White).padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center) {
        key(attempt) {
            var status by remember(layout) { mutableStateOf<Boolean?>(null) }
            val updateStatus by rememberUpdatedState<(Boolean) -> Unit> { status = it }
            LaunchedEffect(score, pages, rowSize, layout, status) { onReady(status == true) }
            AndroidView(
                factory = { context -> ScoreView(context, { updateStatus(it) }, { onTap(it) }) },
                modifier = Modifier.fillMaxSize().clipToBounds().alpha(if (covered) 0f else 1f),
                onRelease = { it.release() },
                update = {
                    it.importantForAccessibility = if (covered) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    it.show(layout, frame)
                }
            )
            when (status) {
                null -> CircularProgressIndicator(Modifier.size(24.dp), color = Accent)
                false -> TextButton(onClick = { attempt++ }) { Text("Не удалось открыть ноты. Повторить") }
                true -> Unit
            }
        }
    }
}
