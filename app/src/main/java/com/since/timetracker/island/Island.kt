package com.since.timetracker.island

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.since.timetracker.data.IslandConfig
import com.since.timetracker.data.Moment
import com.since.timetracker.data.MomentRepository

/** The settings of the floating island, shared by the app's screens and [IslandService]. */
object Island {
    private var state by mutableStateOf<IslandConfig?>(null)

    fun config(context: Context): IslandConfig =
        state ?: MomentRepository(context).loadIsland().also { state = it }

    /** Saves [next] and moves or hides the island on the screen right away. */
    fun update(context: Context, next: IslandConfig) {
        store(context, next)
        refresh(context)
    }

    internal fun store(context: Context, next: IslandConfig) {
        if (next == state) return
        state = next
        MomentRepository(context).saveIsland(next)
    }

    fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** The date to show now, or null if the island is off or its date is hidden or gone. */
    internal fun moment(context: Context): Moment? {
        val id = config(context).momentId ?: return null
        val repo = MomentRepository(context)
        val hidePrivate = repo.loadPrivacy().hideInWidget
        return repo.loadMoments().firstOrNull { it.id == id && !(it.isPrivate && hidePrivate) }
    }

    fun refresh(context: Context) {
        val running = IslandService.running
        if (running != null) {
            running.reload()
            return
        }
        // A service that is still starting looks at the settings by itself, so there is nothing to stop
        if (!allowed(context) || moment(context) == null) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, IslandService::class.java))
        } catch (e: IllegalStateException) {
            // Android refuses some starts from the background. Opening the app starts it again.
            Log.w("SinceIsland", "Could not start the island", e)
        }
    }
}
