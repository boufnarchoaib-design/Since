package com.since.timetracker.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.since.timetracker.data.CameraSpot
import com.since.timetracker.data.IslandConfig
import com.since.timetracker.data.IslandContent
import com.since.timetracker.data.TimeParts
import com.since.timetracker.data.westernDigits
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A black pill that grows into a card when tapped. The window is only as large as what it shows, so
 * the apps below keep their touches. It takes the full card size while the card opens and closes.
 */
@SuppressLint("ViewConstructor", "RtlHardcoded")
internal class IslandView(
    context: Context,
    private val onOpenApp: () -> Unit,
    private val onResize: (view: IslandView, x: Int, y: Int, width: Int, height: Int) -> Unit
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val pill = FrameLayout(context)

    private val smallIcon = text(Color.WHITE)
    private val smallCount = text(Color.WHITE, bold = true)
    private val smallClock = clock(Color.WHITE)
    private val cameraGap = View(context)
    private val small = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    private val bigIcon = text(Color.WHITE)
    private val bigTitle = text(Color.WHITE, bold = true)
    private val bigDate = text(MUTED)
    private val bigCount = text(ACCENT, bold = true)
    private val bigLabel = text(MUTED)
    private val bigClock = clock(ACCENT)
    private val big = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    /** Stands in for both icons while the card opens or closes, and travels from one to the other. */
    private val flyingIcon = text(Color.WHITE)

    private var config = IslandConfig()
    private var screenWidth = 0
    private var statusBar = 0
    private var expanded = false
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var leaving = false
    private val collapseLater = Runnable { setExpanded(false) }

    // Set by [measureSizes], in pixels
    private var smallWidth = 0
    private var smallHeight = 0
    private var bigWidth = 0
    private var bigHeight = 0

    /** The width of the closed island without room for a camera. */
    var contentWidth = 0
        private set

    init {
        pill.setBackgroundColor(Color.BLACK)
        pill.clipToOutline = true
        pill.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radius = min(view.height / 2f, dp(CARD_RADIUS))
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        // The camera is on a fixed side, whatever the language
        small.layoutDirection = LAYOUT_DIRECTION_LTR
        buildBig()
        pill.addView(small, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        pill.addView(big, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        big.alpha = 0f
        flyingIcon.textSize = BIG_ICON
        flyingIcon.pivotX = 0f
        flyingIcon.pivotY = 0f
        flyingIcon.visibility = INVISIBLE
        flyingIcon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        pill.addView(flyingIcon, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
        pill.stateListAnimator = pressAnimator()
        alpha = 0f
        scaleX = 0.3f
        scaleY = 0.3f
        addView(pill, LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
        pill.setOnClickListener {
            if (expanded) {
                setExpanded(false)
                onOpenApp()
            } else {
                setExpanded(true)
            }
        }
    }

    private fun buildBig() {
        big.layoutDirection = resources.configuration.layoutDirection
        big.setPaddingRelative(dpInt(16f), dpInt(12f), dpInt(18f), dpInt(12f))
        bigIcon.textSize = BIG_ICON
        bigTitle.textSize = 16f
        bigTitle.isSingleLine = false
        bigTitle.maxLines = 2
        // Next to the icon, also when the title and the app differ in reading direction
        bigTitle.textAlignment = TEXT_ALIGNMENT_VIEW_START
        bigDate.textAlignment = TEXT_ALIGNMENT_VIEW_START
        bigDate.textSize = 13f
        bigCount.textSize = 18f
        bigLabel.textSize = 13f
        bigClock.textSize = 14f

        val names = column(Gravity.START).apply {
            addView(bigTitle)
            addView(bigDate)
        }
        val countRow = LinearLayout(context).apply {
            gravity = Gravity.BOTTOM
            addView(bigCount)
            addView(bigLabel, margins(start = 4f))
        }
        val numbers = column(Gravity.END).apply {
            addView(countRow, margins(0f))
            addView(bigClock, margins(0f))
        }
        big.addView(bigIcon)
        big.addView(
            names,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dpInt(12f)
                marginEnd = dpInt(12f)
            }
        )
        big.addView(numbers)
    }

    fun setContent(content: IslandContent) {
        // On the last day before a date the clock is all there is to show
        val clockOnly = content.count.isEmpty()
        smallIcon.text = content.icon
        flyingIcon.text = content.icon
        val changed = smallCount.text.isNotEmpty() && smallCount.text.toString() != content.count
        smallCount.setTextOrHide(content.count)
        if (changed) roll(smallCount, bigCount)
        smallClock.follow(content.clock.takeIf { clockOnly })

        bigIcon.text = content.icon
        bigTitle.text = content.title
        bigDate.setTextOrHide(content.date)
        bigCount.setTextOrHide(content.count)
        bigLabel.setTextOrHide(content.label)
        bigClock.follow(content.clock)
        pill.contentDescription =
            listOf(content.title, content.count, content.label).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** Call after [setContent] too, because the texts decide how wide the island is. */
    fun applyConfig(next: IslandConfig, screenWidth: Int, statusBar: Int) {
        config = next
        this.screenWidth = screenWidth
        this.statusBar = statusBar
        arrangeSmall()
        measureSizes()
        fitWindow()
        drawProgress()
    }

    /** Pops in when the island turns on. Also calls off [disappear]. */
    fun appear() {
        leaving = false
        centerPivot()
        animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(420L).setInterpolator(DecelerateInterpolator(2.5f)).withEndAction(null).start()
    }

    /** Shrinks away, then runs [onGone]. */
    fun disappear(onGone: () -> Unit) {
        if (leaving) return
        leaving = true
        setExpanded(false)
        centerPivot()
        animate().alpha(0f).scaleX(0.3f).scaleY(0.3f)
            .setDuration(220L).setInterpolator(AccelerateInterpolator())
            .withEndAction { if (leaving) onGone() }.start()
    }

    /** Grow from the middle of the closed island. The window may be wider and reaches lower. */
    private fun centerPivot() {
        pivotX = if (animator != null) smallLeft() + smallWidth / 2f else smallWidth / 2f
        pivotY = smallHeight / 2f
    }

    /** The new number drops in from above. */
    private fun roll(vararg views: View) {
        for (view in views) {
            view.translationY = -dp(14f)
            view.alpha = 0f
            view.animate().translationY(0f).alpha(1f).setDuration(520L).setInterpolator(SPRING).start()
        }
    }

    private fun pressAnimator() = StateListAnimator().apply {
        fun scaleTo(value: Float, time: Long) = ObjectAnimator.ofPropertyValuesHolder(
            pill,
            PropertyValuesHolder.ofFloat(View.SCALE_X, value),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, value)
        ).setDuration(time)
        addState(intArrayOf(android.R.attr.state_pressed), scaleTo(0.94f, 90L))
        addState(intArrayOf(), scaleTo(1f, 160L))
    }

    fun setPillVisible(visible: Boolean) {
        val next = if (visible) VISIBLE else INVISIBLE
        if (pill.visibility == next) return
        pill.visibility = next
        if (!visible) setExpanded(false)
    }

    private fun arrangeSmall() {
        val scale = config.scale
        smallIcon.textSize = 14f * scale
        smallCount.textSize = 14f * scale
        smallClock.textSize = 14f * scale
        val gap = LinearLayout.LayoutParams(dpInt(config.cameraGap), 1)
        val order = when (config.camera) {
            CameraSpot.NONE -> listOf(smallIcon, smallCount, smallClock)
            CameraSpot.LEFT -> listOf(cameraGap, smallIcon, smallCount, smallClock)
            CameraSpot.MIDDLE -> listOf(smallIcon, cameraGap, smallCount, smallClock)
            CameraSpot.RIGHT -> listOf(smallIcon, smallCount, smallClock, cameraGap)
        }
        val current = (0 until small.childCount).map(small::getChildAt)
        if (current != order) {
            small.removeAllViews()
            order.forEach { small.addView(it) }
        }
        order.forEachIndexed { index, view ->
            view.layoutParams = when {
                view === cameraGap -> gap
                // The gap already keeps the texts apart
                index == 0 || order[index - 1] === cameraGap -> margins(0f)
                else -> margins(6f * scale)
            }
        }
        val end = dpInt(IslandConfig.END_PADDING * scale)
        // Text needs more room than the camera, which is round like the end of the island
        val textEnd = dpInt((IslandConfig.END_PADDING + 5f) * scale)
        small.setPadding(
            if (config.camera == CameraSpot.LEFT) end else textEnd,
            0,
            if (config.camera == CameraSpot.RIGHT) end else textEnd,
            0
        )
    }

    private fun measureSizes() {
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        small.measure(free, free)
        smallHeight = dpInt(config.height)
        smallWidth = small.measuredWidth.coerceAtLeast(smallHeight)
        contentWidth = smallWidth - if (config.camera == CameraSpot.NONE) 0 else dpInt(config.cameraGap)

        bigWidth = min(screenWidth - 2 * dpInt(CARD_MARGIN), dpInt(CARD_WIDTH)).coerceAtLeast(smallWidth)
        big.layoutParams = LayoutParams(bigWidth, LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        big.measure(MeasureSpec.makeMeasureSpec(bigWidth, MeasureSpec.EXACTLY), free)
        bigHeight = big.measuredHeight.coerceAtLeast(smallHeight)
    }

    private fun setExpanded(next: Boolean) {
        removeCallbacks(collapseLater)
        if (next) postDelayed(collapseLater, OPEN_MILLIS)
        if (next == expanded) return
        expanded = next
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, if (next) 1f else 0f).apply {
            duration = if (next) 560L else 320L
            interpolator = if (next) SPRING else DecelerateInterpolator(1.6f)
            addUpdateListener {
                progress = it.animatedValue as Float
                drawProgress()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    // A newer animation took over
                    if (animator !== animation) return
                    animator = null
                    fitWindow()
                    drawProgress()
                }
            })
        }
        fitWindow()
        animator?.start()
    }

    private fun smallLeft() = dp(config.leftFor(smallWidth / density, screenWidth / density)).roundToInt()

    private fun bigLeft() = (smallLeft() + smallWidth / 2 - bigWidth / 2)
        .coerceIn(dpInt(CARD_MARGIN), (screenWidth - bigWidth - dpInt(CARD_MARGIN)).coerceAtLeast(dpInt(CARD_MARGIN)))

    /** The window is the closed island, or everything the opening card can cover. */
    private fun fitWindow() {
        if (screenWidth == 0) return
        val top = dpInt(config.y)
        if (expanded || animator != null) {
            // The card overshoots a little while it opens
            onResize(this, 0, top, screenWidth, bigDrop() + (bigHeight * 1.2f).roundToInt())
        } else {
            // Android keeps touches on the status bar, so the island also takes them just below it
            val reach = if (top < statusBar) statusBar + dpInt(TOUCH_REACH) - top else 0
            onResize(this, smallLeft(), top, smallWidth, smallHeight.coerceAtLeast(reach))
        }
    }

    /** How far the card moves down while it opens, to clear the clock and icons of the status bar. */
    private fun bigDrop() = (statusBar + dpInt(4f) - dpInt(config.y)).coerceAtLeast(0)

    private fun drawProgress() {
        val wide = expanded || animator != null
        fun between(from: Int, to: Int) = (from + (to - from) * progress).roundToInt().coerceAtLeast(1)
        val params = pill.layoutParams as LayoutParams
        params.width = between(smallWidth, bigWidth)
        params.height = between(smallHeight, bigHeight)
        params.topMargin = (bigDrop() * progress).roundToInt().coerceAtLeast(0)
        params.leftMargin = if (wide) between(smallLeft(), bigLeft()) else 0
        pill.layoutParams = params
        pill.invalidateOutline()
        small.alpha = (1f - progress * 2.5f).coerceIn(0f, 1f)
        val shown = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
        big.alpha = shown
        // The texts settle into place just behind the growing card
        big.translationY = dp(10f) * (1f - shown)
        flyIcon(params.width, params.height)
    }

    private fun flyIcon(width: Int, height: Int) {
        val moving = animator != null && smallIcon.width > 0 && bigIcon.width > 0
        flyingIcon.visibility = if (moving) VISIBLE else INVISIBLE
        smallIcon.alpha = if (moving) 0f else 1f
        bigIcon.alpha = if (moving) 0f else 1f
        if (!moving) return
        val part = progress.coerceIn(0f, 1f)
        fun between(from: Float, to: Float) = from + (to - from) * part
        // Both rows are centered in the pill, whatever its size is right now
        val smallX = (width - small.width) / 2f + smallIcon.left
        val bigX = (width - big.width) / 2f + bigIcon.left
        val smallY = (height - smallIcon.height) / 2f
        val bigY = (height - big.height) / 2f + bigIcon.top
        flyingIcon.translationX = between(smallX, bigX)
        flyingIcon.translationY = between(smallY, bigY)
        val size = between(smallIcon.textSize / bigIcon.textSize, 1f)
        flyingIcon.scaleX = size
        flyingIcon.scaleY = size
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_OUTSIDE -> setExpanded(false)
            // Below the closed island, or beside the open card while its window spans the screen
            MotionEvent.ACTION_UP -> setExpanded(!expanded)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(collapseLater)
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun text(color: Int, bold: Boolean = false) = TextView(context).apply { style(color, bold) }

    private fun clock(color: Int) = IslandClock(context).apply { style(color, bold = true) }

    private fun TextView.style(color: Int, bold: Boolean) {
        setTextColor(color)
        includeFontPadding = false
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        // Digits of equal width keep the island from wobbling every second
        fontFeatureSettings = "tnum"
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun TextView.setTextOrHide(value: String) {
        text = value
        visibility = if (value.isEmpty()) GONE else VISIBLE
    }

    private fun Chronometer.follow(time: TimeParts?) {
        if (time == null) {
            stop()
            visibility = GONE
            return
        }
        visibility = VISIBLE
        isCountDown = time.future
        val now = SystemClock.elapsedRealtime()
        base = if (time.future) now + time.clockMillis else now - time.clockMillis
        start()
    }

    private fun column(side: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = side
    }

    private fun margins(start: Float) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { marginStart = dpInt(start) }

    private fun dp(value: Float) = value * density

    private fun dpInt(value: Float) = dp(value).roundToInt()

    private companion object {
        const val CARD_WIDTH = 360f
        const val CARD_MARGIN = 10f
        const val CARD_RADIUS = 28f
        const val TOUCH_REACH = 12f
        const val BIG_ICON = 26f
        /** Shoots past the end by about 4% and settles, like a soft spring. */
        val SPRING = TimeInterpolator { t -> if (t >= 1f) 1f else 1f - exp(-9f * t) * cos(9f * t) }
        const val OPEN_MILLIS = 6_000L
        val ACCENT = Color.parseColor("#B9A7FF")
        val MUTED = Color.parseColor("#B8B4C4")
    }
}

/** Android writes the time itself, with Arabic digits in some countries. */
@SuppressLint("ViewConstructor")
private class IslandClock(context: Context) : Chronometer(context) {
    override fun setText(text: CharSequence?, type: BufferType?) = super.setText(text?.let(::westernDigits), type)
}
