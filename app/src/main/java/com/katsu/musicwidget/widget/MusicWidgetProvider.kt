package com.katsu.musicwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.katsu.musicwidget.media.MediaListenerService

/** Shared provider; each size registers its own subclass so it appears separately in the picker. */
abstract class MusicWidgetProvider : AppWidgetProvider() {

    abstract val size: WidgetSize

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.update(context, size, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        // Resized: re-measure and re-render this instance.
        WidgetUpdater.update(context, size, intArrayOf(appWidgetId))
    }

    override fun onEnabled(context: Context) {
        MediaListenerService.ensureBound(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetUpdater.forget(appWidgetIds)
    }
}

class Widget1x1Provider : MusicWidgetProvider() { override val size = WidgetSize.S1x1 }
class Widget2x1Provider : MusicWidgetProvider() { override val size = WidgetSize.S2x1 }
class Widget2x2Provider : MusicWidgetProvider() { override val size = WidgetSize.S2x2 }
class Widget4x1Provider : MusicWidgetProvider() { override val size = WidgetSize.S4x1 }
class Widget4x2Provider : MusicWidgetProvider() { override val size = WidgetSize.S4x2 }
