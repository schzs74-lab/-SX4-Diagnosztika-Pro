package hu.sx4.diagnosztika

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Swipeable instrument pages built from a [DashboardLayout]. Display only; it sends nothing to the car.
 * A long press on an instrument reports it through [onEdit]; [apply] rebuilds the pages after a change.
 */
internal class InstrumentPanel(context: Context, layout: DashboardLayout = DashboardLayout.default) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val stage = FrameLayout(context)
    private val dotRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
    private val pages = mutableListOf<LinearLayout>()
    private val dots = mutableListOf<View>()
    val gauges = mutableListOf<GaugeView>()
    var layout: DashboardLayout = layout
        private set
    var page = 0
        private set
    /** Called with the PID of a long-pressed instrument. */
    var onEdit: ((Int) -> Unit)? = null

    private val swipe = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vx) < abs(vy) || abs(vx) < 300 * d) return false
            show(if (vx < 0) page + 1 else page - 1); return true
        }
    })

    init {
        orientation = VERTICAL; tag = DashboardUi.INSTRUMENTS
        addView(stage, LayoutParams(-1, -2))
        addView(dotRow, LayoutParams(-1, -2))
        apply(layout)
    }

    // The detector also sees touches that start on an instrument (those are long-clickable and consume them).
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { swipe.onTouchEvent(ev); return super.dispatchTouchEvent(ev) }

    // Consume touches between instruments so a fling starting there still arrives.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    /** Rebuilds every page from [next]; values reappear with the next refresh. */
    fun apply(next: DashboardLayout) {
        layout = next
        stage.removeAllViews(); dotRow.removeAllViews(); pages.clear(); dots.clear(); gauges.clear()
        next.pages.forEach { slots -> pages += page(slots).also { stage.addView(it, FrameLayout.LayoutParams(-1, -2)) } }
        pages.indices.forEach { index ->
            val dot = View(context)
            dots += dot
            dotRow.addView(FrameLayout(context).apply {
                tag = "gauge-page-$index"; isClickable = true; isFocusable = true
                contentDescription = "Műszerfal ${index + 1}. oldal"
                setOnClickListener { show(index) }
                addView(dot, FrameLayout.LayoutParams(px(8), px(8), Gravity.CENTER))
            }, LayoutParams(px(48), px(48)))
        }
        show(page)
    }

    fun show(index: Int) {
        page = index.coerceIn(pages.indices)
        pages.forEachIndexed { i, p -> p.visibility = if (i == page) VISIBLE else GONE }
        dots.forEachIndexed { i, dot ->
            dot.layoutParams = (dot.layoutParams as FrameLayout.LayoutParams).apply { width = px(if (i == page) 20 else 8) }
            dot.background = GradientDrawable().apply {
                setColor(if (i == page) GaugeView.ACCENT else GaugeView.LINE); cornerRadius = 4 * d
            }
            (dot.parent as View).isSelected = i == page
        }
    }

    fun update(supported: Set<Int>, latest: Map<Int, Pair<Double?, Long>>, now: Long, staleAfterMs: (Int) -> Long) {
        for (gauge in gauges) gauge.show(Gauges.reading(gauge.spec, supported, latest, now, staleAfterMs))
    }

    fun clear() { for (gauge in gauges) gauge.show(GaugeReading.NoData) }

    /** Consecutive slots of the same style share rows: big dials alone, dials in pairs, readouts in threes. */
    private fun page(slots: List<GaugeSlot>) = LinearLayout(context).apply {
        orientation = VERTICAL
        if (slots.isEmpty()) addView(TextView(context).apply {
            text = "Üres oldal • a „Műszer hozzáadása” gombbal tehetsz ide műszert"
            setTextColor(GaugeView.MUTED); textSize = 14f; gravity = Gravity.CENTER
            setPadding(px(16), px(48), px(16), px(48))
        })
        var i = 0
        while (i < slots.size) {
            val style = slots[i].style
            val run = slots.drop(i).takeWhile { it.style == style }
            when (style) {
                GaugeStyle.BIG -> run.forEach { addView(gauge(it), LayoutParams(px(250), -2).apply { gravity = Gravity.CENTER_HORIZONTAL }) }
                GaugeStyle.DIAL -> run.chunked(2).forEach { addView(row(it, 2)) }
                GaugeStyle.DIGITAL -> run.chunked(3).forEach { addView(row(it, 3), LayoutParams(-1, -2).apply { topMargin = px(6) }) }
            }
            i += run.size
        }
    }

    /** A row always has [columns] equal cells, so a lone instrument keeps the same size as its neighbours. */
    private fun row(slots: List<GaugeSlot>, columns: Int) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        for (c in 0 until columns) {
            val view = slots.getOrNull(c)?.let { gauge(it) } ?: View(context)
            addView(view, LayoutParams(0, -2, 1f).apply { setMargins(px(3), px(3), px(3), px(3)) })
        }
    }

    private fun gauge(slot: GaugeSlot): GaugeView {
        val spec = Gauges.spec(slot.pid)!!
        return GaugeView(context, spec, digital = slot.style == GaugeStyle.DIGITAL).also { view ->
            gauges += view
            view.setOnLongClickListener { onEdit?.invoke(slot.pid); onEdit != null }
        }
    }

    private fun px(value: Int) = (value * d + .5f).toInt()
}
