package com.since.timetracker.island

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.since.timetracker.MainActivity
import com.since.timetracker.R
import com.since.timetracker.data.CameraHole
import com.since.timetracker.data.IslandContent
import com.since.timetracker.data.Moment
import com.since.timetracker.data.MomentRepository
import com.since.timetracker.data.tr
import kotlin.math.min
import kotlin.math.roundToInt

/** Keeps the floating island on the screen. It runs only while the island is on. */
class IslandService : Service() {
    private lateinit var windows: WindowManager
    private var island: IslandView? = null
    private var moment: Moment? = null
    private var hideDetails = false

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = showContent()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        windows = getSystemService(WindowManager::class.java)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
        // The running clock ticks by itself. This only keeps the number of days right.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, clockReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            Island.store(this, Island.config(this).copy(momentId = null))
        }
        reload()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Text size, language and screen size are read when the view is built
        removeIsland()
        reload()
    }

    override fun onDestroy() {
        running = null
        unregisterReceiver(clockReceiver)
        removeIsland()
        super.onDestroy()
    }

    /** Reads the settings again and shows, moves or removes the island. */
    fun reload() {
        val next = if (Island.allowed(this)) Island.moment(this) else null
        moment = next
        if (next == null) {
            val view = island
            if (view == null || !view.isShown) stopSelf() else view.disappear(::stopSelf)
            return
        }
        val lock = MomentRepository(this).loadAppLock()
        hideDetails = lock.enabled && lock.hideNotifDetails
        // Sideways is for videos and games, so stay out of the way
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            removeIsland()
            return
        }
        if (island == null) addIsland()
        showContent()
        island?.appear()
    }

    private fun showContent() {
        val view = island ?: return
        // While it leaves there is no date any more
        val shown = moment ?: return
        view.setContent(IslandContent.of(shown, hideDetails))
        place(view)
    }

    private fun addIsland() {
        val view = IslandView(this, onOpenApp = ::openApp, onResize = ::moveWindow)
        view.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.setPillVisible(insets.isVisible(WindowInsets.Type.statusBars()))
            }
            insets
        }
        try {
            windows.addView(view, windowParams())
            island = view
        } catch (e: RuntimeException) {
            // The permission can go away at any moment
            Log.w("SinceIsland", "Could not show the island", e)
            stopSelf()
        }
    }

    private fun removeIsland() {
        island?.let { windows.removeView(it) }
        island = null
    }

    private fun place(view: IslandView) {
        val density = resources.displayMetrics.density
        val screenWidth = screenWidth()
        var config = Island.config(this)
        if (config.auto) {
            view.applyConfig(config, screenWidth, statusBarHeight())
            config = config.fitted(
                hole = cameraHole(),
                contentWidth = view.contentWidth / density,
                screenWidth = screenWidth / density,
                statusBar = statusBarHeight() / density
            )
            // The sliders start from here when someone switches to manual
            Island.store(this, config)
        }
        view.applyConfig(config, screenWidth, statusBarHeight())
    }

    private fun moveWindow(view: IslandView, x: Int, y: Int, width: Int, height: Int) {
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        if (params.x == x && params.y == y && params.width == width && params.height == height) return
        params.x = x
        params.y = y
        params.width = width
        params.height = height
        windows.updateViewLayout(view, params)
    }

    @SuppressLint("RtlHardcoded")
    private fun windowParams() = WindowManager.LayoutParams(
        1,
        1,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        },
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        // The camera doesn't move when the language runs right to left
        gravity = Gravity.TOP or Gravity.LEFT
        stayPut()
        title = "Since island"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun display(): Display =
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    private fun screenWidth(): Int {
        val size = android.graphics.Point()
        @Suppress("DEPRECATION")
        display().getRealSize(size)
        return size.x
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    /** Android tells apps about the hole from version 10. Older phones need the manual settings. */
    private fun cameraHole(): CameraHole? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cutout = display().cutout ?: return null
        val bounds = RectF(cutout.boundingRectTop)
        if (bounds.isEmpty) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The path follows the hole itself, while the rectangle often reaches up to the screen edge
            val exact = RectF()
            cutout.cutoutPath?.computeBounds(exact, true)
            if (!exact.isEmpty && RectF.intersects(exact, bounds)) bounds.intersect(exact)
        }
        val density = resources.displayMetrics.density
        val radius = min(bounds.width(), bounds.height()) / 2
        return CameraHole(bounds.left / density, bounds.right / density, (bounds.bottom - radius) / density)
    }

    private fun openApp() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, tr("Floating island"), NotificationManager.IMPORTANCE_MIN)
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val off = PendingIntent.getService(
            this, 0, Intent(this, IslandService::class.java).setAction(ACTION_TURN_OFF), flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_since)
            .setContentTitle(tr("The floating island is on"))
            .setContentIntent(open)
            .addAction(0, tr("Turn off"), off)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "since_island"
        private const val NOTIFICATION_ID = 99_800
        private const val ACTION_TURN_OFF = "com.since.timetracker.ACTION_ISLAND_OFF"

        /** Set while the service is alive. Services run on the main thread, and so do its callers. */
        @SuppressLint("StaticFieldLeak")
        internal var running: IslandService? = null
            private set
    }
}

/**
 * Android slides a window that moves to its new place. The island animates by itself inside the window,
 * and both together make it jump to the side.
 */
@SuppressLint("DiscouragedPrivateApi", "PrivateApi")
private fun WindowManager.LayoutParams.stayPut() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        setCanPlayMoveAnimation(false)
    } else {
        // Only looks less smooth where this is not allowed
        runCatching {
            val flags = WindowManager.LayoutParams::class.java.getDeclaredField("privateFlags")
            flags.setInt(this, flags.getInt(this) or 0x40) // PRIVATE_FLAG_NO_MOVE_ANIMATION
        }
    }
}
