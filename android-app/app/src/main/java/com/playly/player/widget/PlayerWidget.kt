package com.playly.player.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import com.playly.player.R

/**
 * The home-screen players (fix round stage 6.3, 2.2: large is 5x2, new 2x2 square); [STRIP] keeps
 * the 2.1 receiver, so placed widgets stay. [showsProgress] variants get the periodic progress tick.
 */
enum class WidgetVariant(val layout: Int, val provider: Class<out AppWidgetProvider>, val showsProgress: Boolean = false) {
    /** 2x1: cover and play. */
    SMALL(R.layout.widget_small, PlayerWidgetSmall::class.java),

    /** 4x1: cover, title, previous / play / next. */
    STRIP(R.layout.widget_player, PlayerWidget::class.java),

    /** 5x2: big cover, title (two lines when tall), artist, progress and the buttons. */
    LARGE(R.layout.widget_large, PlayerWidgetLarge::class.java, showsProgress = true),

    /** 2x2: the cover fills the tile, title on a scrim, play / pause in the corner. */
    SQUARE(R.layout.widget_square, PlayerWidgetSquare::class.java);

    fun ids(context: Context): IntArray = runCatching {
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, provider))
    }.getOrNull() ?: IntArray(0)

    companion object {
        /** The variants the service refreshes now and then while playing. */
        val TICKING: Set<WidgetVariant> = entries.filter { it.showsProgress }.toSet()
    }
}

/**
 * Shared receiver: a refresh (placed, resized, launcher restart) draws the last known state.
 * The service pushes every change itself, so there is no update period.
 */
abstract class BasePlayerWidget(private val variant: WidgetVariant) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRenderer.refresh(context, variant, appWidgetIds, goAsync())
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        WidgetRenderer.refresh(context, variant, intArrayOf(appWidgetId), goAsync())
    }
}

/** The 4x1 strip; the class name is the one 2.1 shipped, so existing widgets keep working. */
class PlayerWidget : BasePlayerWidget(WidgetVariant.STRIP)

class PlayerWidgetSmall : BasePlayerWidget(WidgetVariant.SMALL)

class PlayerWidgetLarge : BasePlayerWidget(WidgetVariant.LARGE)

class PlayerWidgetSquare : BasePlayerWidget(WidgetVariant.SQUARE)
