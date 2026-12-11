package io.github.mangi.eta.agent.overlay.panel

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger

/**
 * 系统级任务悬浮面板：TYPE_APPLICATION_OVERLAY，显示在其他应用之上。
 *
 * 纯 View 实现（不用 Compose），由 AgentRuntimeService 驱动：
 * 每秒轮询 AgentTimelineStore，运行中显示、结束即隐藏。可拖动、点击展开/收起、可直接停止。
 */
internal object AgentTimelineWindow {

    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var titleView: TextView? = null
    private var detailView: TextView? = null
    private var stopView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var handler: Handler? = null
    private var running = false
    private var expanded = false
    private var appContext: Context? = null

    fun start(context: Context) {
        if (running) return
        appContext = context.applicationContext
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        handler = Handler(Looper.getMainLooper())
        running = true
        handler?.post(tick)
    }

    fun stop() {
        running = false
        handler?.removeCallbacksAndMessages(null)
        handler = null
        root?.let { view -> runCatching { windowManager?.removeView(view) } }
        root = null
        titleView = null
        detailView = null
        stopView = null
        params = null
        windowManager = null
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { sync() }
            // 只在还有任务在跑时继续轮询；空闲时停掉，别让它一直空转。
            handler?.postDelayed(this, if (AgentTimelineStore.isShowing()) 1000 else 5000)
        }
    }

    private fun sync() {
        val state = AgentTimelineStore.state
        if (!AgentTimelineStore.isShowing()) {
            root?.visibility = View.GONE
            // 任务结束时把展开状态也重置，避免下一次运行直接以大窗形态冒出来。
            if (state.phase != "running") expanded = false
            return
        }
        if (root == null) create()
        val view = root ?: return
        view.visibility = View.VISIBLE
        val last = state.steps.lastOrNull() ?: return
        val elapsed = (System.currentTimeMillis() - last.at) / 1000
        val stall = state.stalled()
        titleView?.text = buildString {
            append(if (stall) "⚠ 疑似卡住 " else "任务 ")
            append(last.title.take(14))
            append("  ").append(elapsed).append("s")
        }
        titleView?.setTextColor(if (stall) Color.parseColor("#FF6B6B") else Color.WHITE)
        if (expanded) {
            detailView?.visibility = View.VISIBLE
            stopView?.visibility = View.VISIBLE
            detailView?.text = buildString {
                append("共 ").append(state.steps.size).append(" 步 · ")
                append(state.totalTokens).append(" tok\n")
                state.steps.takeLast(4).forEach { append("· ").append(it.title.take(22)).append('\n') }
            }
        } else {
            detailView?.visibility = View.GONE
            stopView?.visibility = View.GONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun create() {
        val context = appContext ?: return
        val wm = windowManager ?: return
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 18, 28, 18)
            background = GradientDrawable().apply {
                cornerRadius = 60f
                setColor(Color.parseColor("#E6202124"))
            }
        }
        val title = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
        }
        val detail = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#B0B0B0"))
            visibility = View.GONE
        }
        val stop = TextView(context).apply {
            text = "停止任务"
            textSize = 12f
            setTextColor(Color.parseColor("#FF6B6B"))
            visibility = View.GONE
            setPadding(0, 16, 0, 0)
            setOnClickListener {
                val runId = AgentTimelineStore.state.runId
                // 先本地标记停止：浮窗立刻收起、计时停住，用户马上有反馈。
                // 取消请求再异步发出去，失败也不会让浮窗一直挂着。
                AgentTimelineStore.markStopped()
                expanded = false
                runCatching { sync() }
                if (runId.isNotBlank()) {
                    Thread {
                        runCatching { AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId) }
                    }.start()
                }
            }
        }
        container.addView(title)
        container.addView(detail)
        container.addView(stop)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 220
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 12) {
                        lp.x = startX + dx
                        lp.y = startY + dy
                        runCatching { wm.updateViewLayout(container, lp) }
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
        container.setOnClickListener {
            expanded = !expanded
            runCatching { sync() }
        }
        runCatching { wm.addView(container, lp) }
        root = container
        titleView = title
        detailView = detail
        stopView = stop
        params = lp
    }
}
