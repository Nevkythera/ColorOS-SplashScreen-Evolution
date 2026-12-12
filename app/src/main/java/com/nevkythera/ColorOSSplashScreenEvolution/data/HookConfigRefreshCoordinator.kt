package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hook 配置刷新的 App 侧调度器。
 *
 * 配置写入后不立刻打扰 Hook 进程，而是等待一小段静默期；静默期内继续修改配置
 * 会重新开始计时，但最终只发一次刷新请求。顶栏通过 [state] 展示刷新进度。
 */
object HookConfigRefreshCoordinator {

    enum class State { IDLE, REFRESHING, DONE }

    private const val DEBOUNCE_MS = 800L
    private const val DONE_KEEP_MS = 1100L
    private const val ACK_TIMEOUT_MS = 2600L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private var debounceJob: Job? = null
    private var finishJob: Job? = null
    private var ackReceiver: BroadcastReceiver? = null
    private var ackReceiverInstalled = false
    private var activeRequestId = Long.MIN_VALUE

    /** 每次配置写入调用；连续调用会重置 800ms 静默期。 */
    fun schedule(context: Context) {
        val appContext = context.applicationContext
        ensureAckReceiver(appContext)

        debounceJob?.cancel()
        finishJob?.cancel()
        activeRequestId = Long.MIN_VALUE
        _state.value = State.REFRESHING

        debounceJob = scope.launch {
            delay(DEBOUNCE_MS)
            val requestId = System.nanoTime()
            activeRequestId = requestId
            val sent = withContext(Dispatchers.IO) {
                XposedRepo.getInstance(appContext).requestHookConfigRefresh(requestId)
            }
            if (!sent) {
                markDone(requestId)
                return@launch
            }
            finishJob = launch {
                delay(ACK_TIMEOUT_MS)
                markDone(requestId)
            }
        }
    }

    private fun ensureAckReceiver(context: Context) {
        if (ackReceiverInstalled) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != XposedRepo.ACTION_CONFIG_CACHE_REFRESHED) return
                val requestId = intent.getLongExtra(XposedRepo.EXTRA_CONFIG_REQUEST_ID, Long.MIN_VALUE)
                markDone(requestId)
            }
        }
        val filter = IntentFilter(XposedRepo.ACTION_CONFIG_CACHE_REFRESHED)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
            ackReceiver = receiver
            ackReceiverInstalled = true
        }
    }

    private fun markDone(requestId: Long) {
        if (activeRequestId != requestId) return
        finishJob?.cancel()
        _state.value = State.DONE
        finishJob = scope.launch {
            delay(DONE_KEEP_MS)
            if (_state.value == State.DONE) _state.value = State.IDLE
        }
    }
}
