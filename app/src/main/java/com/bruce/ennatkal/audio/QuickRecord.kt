package com.bruce.ennatkal.audio

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.bruce.ennatkal.R
import com.bruce.ennatkal.ui.ACTION_RECORD
import com.bruce.ennatkal.ui.MainActivity

/** Intent that opens En Natkal, asks to unlock, then starts recording. */
fun recordIntent(ctx: Context): Intent =
    Intent(ctx, MainActivity::class.java)
        .setAction(ACTION_RECORD)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

fun recordPendingIntent(ctx: Context): PendingIntent =
    PendingIntent.getActivity(
        ctx, 7, recordIntent(ctx),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

/** Home-screen widget: one big mic button. */
class RecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_record).apply {
            setOnClickPendingIntent(R.id.widget_root, recordPendingIntent(context))
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}

/** Quick Settings tile ("swipe down → tap"). */
class RecordTileService : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(recordPendingIntent(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(recordIntent(this))
        }
    }
}
