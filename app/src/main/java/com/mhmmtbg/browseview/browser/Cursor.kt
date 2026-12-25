package com.mhmmtbg.browseview.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import com.mhmmtbg.browseview.video.PageScripts
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** Ekrandaki sanal fare imleci ve yakındaki tıklanabilir öğenin vurgusu (düz çizim, gölgesiz). */
class CursorView(ctx: Context) : View(ctx) {
    var cx = 0f
    var cy = 0f
    var highlight: RectF? = null
        set(value) {
            field = value
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(20, 22, 26); style = Paint.Style.STROKE; strokeWidth = 1.6f * d; strokeJoin = Paint.Join.ROUND
    }
    private val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(44, 195, 180); style = Paint.Style.STROKE; strokeWidth = 2.5f * d
    }
    private val arrow = Path()

    init {
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    fun moveTo(x: Float, y: Float) {
        cx = x
        cy = y
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        highlight?.let { r ->
            val p = 3 * d
            canvas.drawRoundRect(r.left - p, r.top - p, r.right + p, r.bottom + p, 6 * d, 6 * d, hl)
        }
        val s = d * 1.15f
        arrow.reset()
        arrow.moveTo(cx, cy)
        arrow.lineTo(cx, cy + 20 * s)
        arrow.lineTo(cx + 5 * s, cy + 15.5f * s)
        arrow.lineTo(cx + 8.5f * s, cy + 23 * s)
        arrow.lineTo(cx + 11.5f * s, cy + 21.6f * s)
        arrow.lineTo(cx + 8 * s, cy + 14.3f * s)
        arrow.lineTo(cx + 14.5f * s, cy + 14.3f * s)
        arrow.close()
        canvas.drawPath(arrow, fill)
        canvas.drawPath(arrow, stroke)
    }
}

/**
 * Yön tuşlarıyla ivmelenen imleç hareketi, kenarda sayfa kaydırma, tıklama ve
 * tıklanabilir öğeye kenetlenme (snap). Koordinatlar [root] görünümüne göredir.
 */
private const val HOLD_DELAY_MS = 250L
private const val RAMP_MS = 1400L

class CursorController(
    private val root: ViewGroup,
    private val view: CursorView,
    private val webView: () -> WebView?,
    private val onTopEdge: () -> Unit,
    private val onMoved: (Float) -> Unit = {},
    /** OK'a uzun basıldı (WebView koordinatları). */
    private val onLongPress: (Float, Float) -> Unit = { _, _ -> },
) {
    private val d = root.resources.displayMetrics.density
    private var left = false
    private var right = false
    private var up = false
    private var down = false
    private var holdStart = 0L
    private var running = false
    private var lastHoverQuery = 0L
    private var lastHover = 0L
    private var topEdgeSince = 0L
    private var lastJsScroll = 0L
    private var jsScrollAccX = 0
    private var jsScrollAccY = 0
    private val choreographer = Choreographer.getInstance()
    private val loc = IntArray(2)
    private val rootLoc = IntArray(2)

    var speedLevel = 2
    var enabled = false
        set(value) {
            field = value
            if (!value) {
                left = false; right = false; up = false; down = false
                view.highlight = null
                view.removeCallbacks(longPress)
                view.removeCallbacks(idleHide)
            }
            view.visibility = if (value) View.VISIBLE else View.GONE
            if (value) wake()
        }

    /** Video izlerken imleç ekranda durmasın: 5 sn dokunulmazsa gizlenir, ilk tuşta geri gelir. */
    private val idleHide = Runnable { if (enabled) view.visibility = View.INVISIBLE }
    private fun wake() {
        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        view.removeCallbacks(idleHide)
        view.postDelayed(idleHide, 5000)
    }

    private var okDown = false
    private val longPress = Runnable {
        if (okDown) {
            okDown = false
            val wv = webView()
            val p = wv?.let { webPoint(it) }
            if (p != null) onLongPress(p.first, p.second)
        }
    }

    fun centerIfNeeded() {
        if (view.cx <= 0f && view.cy <= 0f && view.width > 0) {
            view.moveTo(view.width / 2f, view.height / 2f)
        }
    }

    private fun anyPressed() = left || right || up || down

    /** Tuş olayını işler; tükettiyse true. */
    fun handleKey(e: KeyEvent): Boolean {
        if (!enabled) return false
        val isDown = e.action == KeyEvent.ACTION_DOWN
        wake()
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> left = isDown
            KeyEvent.KEYCODE_DPAD_RIGHT -> right = isDown
            KeyEvent.KEYCODE_DPAD_UP -> up = isDown
            KeyEvent.KEYCODE_DPAD_DOWN -> down = isDown
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                // Kısa basış tıklar, uzun basış bağlantı menüsünü açar
                if (isDown && e.repeatCount == 0) {
                    okDown = true
                    view.postDelayed(longPress, 550)
                } else if (isDown && e.isLongPress && okDown) {
                    view.removeCallbacks(longPress)
                    longPress.run()
                } else if (!isDown) {
                    view.removeCallbacks(longPress)
                    if (okDown) click()
                    okDown = false
                }
                return true
            }
            else -> return false
        }
        if (isDown && e.repeatCount == 0) {
            if (!running) holdStart = SystemClock.uptimeMillis()
            view.highlight = null
            step(nudge = true)
        }
        if (anyPressed() && !running) {
            running = true
            lastFrameNs = 0L
            choreographer.postFrameCallback(frame)
        }
        if (!anyPressed()) {
            running = false
            topEdgeSince = 0L
            querySnap(snap = true)
        }
        return true
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!anyPressed() || !enabled) {
                running = false
                return
            }
            // Hız kare sayısından bağımsız: 120 Hz ekranda da aynı
            val dt = if (lastFrameNs == 0L) 1f else ((frameTimeNanos - lastFrameNs) / 16_666_667f).coerceIn(0.25f, 3f)
            lastFrameNs = frameTimeNanos
            step(nudge = false, dt = dt)
            choreographer.postFrameCallback(this)
        }
    }

    private var lastFrameNs = 0L

    private fun step(nudge: Boolean, dt: Float = 1f) {
        val held = SystemClock.uptimeMillis() - holdStart
        // Kısa basış: tek, küçük ve hassas adım. Basılı tutunca 0,25 sn sonra yavaşça başlar
        // ve kademeli hızlanır; böylece hedefin üstünde durmak kolaylaşır.
        val tap = when (speedLevel) { 1 -> 4f; 3 -> 9f; else -> 6f } * d
        val maxV = when (speedLevel) { 1 -> 7f; 3 -> 16f; else -> 11f } * d
        val v = if (nudge) {
            tap
        } else {
            val t = held - HOLD_DELAY_MS
            if (t <= 0) return
            val ramp = (t / RAMP_MS.toFloat()).coerceIn(0f, 1f)
            ((1.2f * d) + (maxV - 1.2f * d) * ramp * ramp) * dt
        }
        var dx = 0f
        var dy = 0f
        if (left) dx -= v
        if (right) dx += v
        if (up) dy -= v
        if (down) dy += v
        move(dx, dy, v)
    }

    private fun move(dx: Float, dy: Float, v: Float) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val edge = 6f * d
        var nx = view.cx + dx
        var ny = view.cy + dy
        var scrollX = 0
        var scrollY = 0
        if (nx < edge) { if (dx < 0) scrollX = -(v * 1.6f).toInt(); nx = edge }
        if (nx > w - edge) { if (dx > 0) scrollX = (v * 1.6f).toInt(); nx = w - edge }
        if (ny < edge) { if (dy < 0) scrollY = -(v * 1.8f).toInt(); ny = edge }
        if (ny > h - edge) { if (dy > 0) scrollY = (v * 1.8f).toInt(); ny = h - edge }
        view.moveTo(nx, ny)
        onMoved(ny)
        if (scrollX != 0 || scrollY != 0) scrollWeb(scrollX, scrollY)
        val now = SystemClock.uptimeMillis()
        // Zayıf TV işlemcileri için seyrek: üzerine gelme olayı ~16/sn, vurgu sorgusu ~4/sn
        if (now - lastHover > 60) {
            lastHover = now
            hover()
        }
        if (now - lastHoverQuery > 250) {
            lastHoverQuery = now
            querySnap(snap = false)
        }
    }

    /** İmlecin WebView içindeki koordinatı (null: imleç WebView üzerinde değil). */
    private fun webPoint(wv: WebView): Pair<Float, Float>? {
        if (!wv.isShown) return null
        wv.getLocationOnScreen(loc)
        view.getLocationOnScreen(rootLoc)
        val x = view.cx - (loc[0] - rootLoc[0])
        val y = view.cy - (loc[1] - rootLoc[1])
        if (x < 0 || y < 0 || x > wv.width || y > wv.height) return null
        return x to y
    }

    private fun scrollWeb(dx: Int, dy: Int) {
        val wv = webView() ?: return
        if (dy < 0 && !wv.canScrollVertically(-1)) {
            // Sayfanın en üstünde yukarıya bir süre basılı tutulursa araç çubuğunu göster (bir kez)
            val now = SystemClock.uptimeMillis()
            if (topEdgeSince == 0L) topEdgeSince = now
            if (now - topEdgeSince > 250) {
                topEdgeSince = Long.MAX_VALUE / 2
                onTopEdge()
            }
        } else if (dy > 0) {
            topEdgeSince = 0L
        }
        val canNative = (dy != 0 && wv.canScrollVertically(sign(dy.toFloat()).toInt())) ||
            (dx != 0 && wv.canScrollHorizontally(sign(dx.toFloat()).toInt()))
        if (canNative) {
            wv.scrollBy(dx, dy)
            return
        }
        // İç kaydırma kapları (overflow:auto) için JS ile kaydır, kareleri biriktirerek
        jsScrollAccX += dx
        jsScrollAccY += dy
        val now = SystemClock.uptimeMillis()
        if (now - lastJsScroll < 48) return
        lastJsScroll = now
        val p = webPoint(wv) ?: return
        val js = PageScripts.scrollAt(p.first, p.second, wv.width, jsScrollAccX, jsScrollAccY)
        jsScrollAccX = 0
        jsScrollAccY = 0
        wv.evaluateJavascript(js, null)
    }

    private fun hover() {
        val wv = webView() ?: return
        val p = webPoint(wv) ?: return
        val t = SystemClock.uptimeMillis()
        val ev = MotionEvent.obtain(t, t, MotionEvent.ACTION_HOVER_MOVE, p.first, p.second, 0)
        ev.source = InputDevice.SOURCE_MOUSE
        wv.dispatchGenericMotionEvent(ev)
        ev.recycle()
    }

    /** İmlecin altındaki görünüme gerçek bir dokunuş gönderir (WebView ya da yerel düğmeler). */
    fun click() {
        // İmleç görünümü kökün iç boşluğu (sistem çubukları) kadar kaymış olabilir
        view.getLocationOnScreen(loc)
        root.getLocationOnScreen(rootLoc)
        val x = view.cx + (loc[0] - rootLoc[0])
        val y = view.cy + (loc[1] - rootLoc[1])
        val t = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        downEv.source = InputDevice.SOURCE_TOUCHSCREEN
        root.dispatchTouchEvent(downEv)
        downEv.recycle()
        val upEv = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0)
        upEv.source = InputDevice.SOURCE_TOUCHSCREEN
        root.dispatchTouchEvent(upEv)
        upEv.recycle()
    }

    private fun querySnap(snap: Boolean) {
        val wv = webView() ?: run { view.highlight = null; return }
        val p = webPoint(wv) ?: run { view.highlight = null; return }
        val radius = (if (snap) 14f else 8f) * d
        val js = PageScripts.nearestClickable(p.first, p.second, wv.width, radius)
        val ox = view.cx - p.first
        val oy = view.cy - p.second
        wv.evaluateJavascript(js) { res ->
            if (!enabled) return@evaluateJavascript
            val s = try {
                if (res == null || res == "null") "" else org.json.JSONArray("[$res]").getString(0)
            } catch (_: Exception) {
                ""
            }
            if (s.isEmpty() || s == "null") {
                view.highlight = null
                return@evaluateJavascript
            }
            try {
                val o = JSONObject(s)
                val l = o.getDouble("l").toFloat() + ox
                val tp = o.getDouble("t").toFloat() + oy
                val w = o.getDouble("w").toFloat()
                val h = o.getDouble("h").toFloat()
                val dist = o.getDouble("d").toFloat()
                val r = RectF(l, tp, l + w, tp + h)
                // Çok büyük alanları (ör. tüm sayfayı kaplayan bağlantı) vurgulama
                if (w > view.width * 0.9f && h > view.height * 0.6f) {
                    view.highlight = null
                    return@evaluateJavascript
                }
                view.highlight = r
                if (snap && dist > 0.5f && !anyPressed()) {
                    val inset = min(6 * d, min(w, h) / 2f)
                    val nx = view.cx.coerceIn(r.left + inset, r.right - inset)
                    val ny = view.cy.coerceIn(r.top + inset, r.bottom - inset)
                    if (abs(nx - view.cx) + abs(ny - view.cy) > 0.5f) view.moveTo(nx, ny)
                }
            } catch (_: Exception) {
                view.highlight = null
            }
        }
    }
}
