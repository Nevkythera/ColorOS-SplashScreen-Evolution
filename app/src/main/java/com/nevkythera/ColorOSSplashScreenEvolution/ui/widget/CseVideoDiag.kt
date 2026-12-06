package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * [CSE-DIAG-OVERLAY] 临时视频播放链路诊断层。
 *
 * 所有引导页视频链路的埋点统一调用 [CseVideoDiag.log]，屏幕浮层 [CseVideoDiagOverlay] 实时显示。
 * 问题定位并修复后，删除本文件，并移除所有 CseVideoDiag.log / CseVideoDiagOverlay 调用即可。
 */
object CseVideoDiag {
    private const val LOG_TAG = "CSE-DIAG"
    private const val MAX_ENTRIES = 400
    private val mainHandler = Handler(Looper.getMainLooper())
    private val startedAtMs = SystemClock.elapsedRealtime()
    private var sequence = 0L

    enum class Level { INFO, OK, WARN, ERROR }

    data class Entry(
        val seq: Long,
        val elapsed: String,
        val tag: String,
        val message: String,
        val level: Level,
    )

    val entries = mutableStateListOf<Entry>()

    /** 可从任意线程调用；logcat 立即写出，UI 列表切回主线程更新。 */
    fun log(tag: String, message: String, level: Level = Level.INFO) {
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val elapsed = String.format(
            Locale.US,
            "%02d:%02d.%03d",
            elapsedMs / 60_000,
            (elapsedMs / 1_000) % 60,
            elapsedMs % 1_000,
        )
        val entry = Entry(sequence++, elapsed, tag, message, level)
        val line = "[$tag] $message"
        when (level) {
            Level.ERROR -> Log.e(LOG_TAG, line)
            Level.WARN -> Log.w(LOG_TAG, line)
            Level.OK -> Log.i(LOG_TAG, line)
            Level.INFO -> Log.d(LOG_TAG, line)
        }
        mainHandler.post {
            entries.add(entry)
            while (entries.size > MAX_ENTRIES) entries.removeAt(0)
        }
    }

    fun clear() {
        mainHandler.post { entries.clear() }
    }
}

/** [CSE-DIAG-OVERLAY] 浮在引导页最上层的诊断面板；点击标题折叠/展开，点击「清空」清屏。 */
@Composable
fun CseVideoDiagOverlay(modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    LaunchedEffect(CseVideoDiag.entries.size) {
        if (CseVideoDiag.entries.isNotEmpty()) {
            listState.animateScrollToItem(CseVideoDiag.entries.size - 1)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(if (expanded) 240.dp else 34.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xCC101014)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "CSE VIDEO DIAG  ${CseVideoDiag.entries.size}",
                color = Color(0xFF7EE787),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = Color(0xFFAAAAAA),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = " 清空",
                color = Color(0xFFFF8080),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.clickable { CseVideoDiag.clear() },
            )
        }
        if (expanded) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                items(CseVideoDiag.entries, key = { it.seq }) { entry ->
                    val color = when (entry.level) {
                        CseVideoDiag.Level.ERROR -> Color(0xFFFF6B6B)
                        CseVideoDiag.Level.WARN -> Color(0xFFFFD47A)
                        CseVideoDiag.Level.OK -> Color(0xFF7EE787)
                        CseVideoDiag.Level.INFO -> Color(0xFFC8D1DA)
                    }
                    Text(
                        text = "${entry.elapsed} ${entry.tag} ${entry.message}",
                        color = color,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
