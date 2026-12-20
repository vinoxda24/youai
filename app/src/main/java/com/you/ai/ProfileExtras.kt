package com.you.ai

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.you.ai.ui.MuseAccount
import java.util.TimeZone

/**
 * v0.3.94 (Bos, ide Osvyn MIT — implementasi sendiri):
 * profil per kartu akun di tab Akun.
 * Isolasi profil sudah jalan lewat androidx.webkit
 * ProfileStore per account.id di MuseWebViewManager;
 * di sini status tidur/bangun + zona waktu per profil.
 */
object ProfileExtras {
    private const val PREFS = "elixir_profile_extras"

    val TIMEZONES = listOf(
        "Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura",
        "Asia/Singapore", "Asia/Tokyo", "UTC",
        "Europe/London", "America/New_York",
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE,
        )

    fun isSleeping(context: Context, accountId: String): Boolean =
        prefs(context).getStringSet("sleeping", emptySet())
            ?.contains(accountId) == true

    fun setSleeping(context: Context, accountId: String, sleeping: Boolean) {
        val p = prefs(context)
        val ids = (p.getStringSet("sleeping", emptySet()) ?: emptySet())
            .toMutableSet()
        if (sleeping) ids.add(accountId) else ids.remove(accountId)
        p.edit().putStringSet("sleeping", ids).apply()
    }

    fun timezone(context: Context, accountId: String): String =
        prefs(context).getString("tz_$accountId", null)
            ?: TimeZone.getDefault().id

    fun setTimezone(context: Context, accountId: String, tz: String) {
        prefs(context).edit().putString("tz_$accountId", tz).apply()
    }

    /** Jam sekarang di zona waktu profil itu, "HH:mm". */
    fun clockText(context: Context, accountId: String): String {
        val fmt = java.text.SimpleDateFormat(
            "HH:mm", java.util.Locale("id", "ID"),
        )
        fmt.timeZone = TimeZone.getTimeZone(timezone(context, accountId))
        return fmt.format(java.util.Date())
    }
}

/** Widget unread: total + rincian per profil, ketuk buka app. */
object UnreadWidget {
    const val PREFS = "elixir_unread_widget"

    fun update(context: Context, accounts: List<MuseAccount>) {
        val total = accounts.sumOf { it.unreadCount }
        val lines = accounts.filter { it.unreadCount > 0 }
            .joinToString("\n") { "${it.label}: ${it.unreadCount}" }
        context.applicationContext.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE,
        ).edit()
            .putInt("total", total)
            .putString("lines", lines)
            .apply()
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, UnreadWidgetProvider::class.java),
        )
        if (ids.isNotEmpty()) {
            val intent = Intent(
                context, UnreadWidgetProvider::class.java,
            ).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            context.sendBroadcast(intent)
        }
    }
}

class UnreadWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        val prefs = context.getSharedPreferences(
            UnreadWidget.PREFS, Context.MODE_PRIVATE,
        )
        val total = prefs.getInt("total", 0)
        val lines = prefs.getString("lines", "") ?: ""
        for (id in ids) {
            val views = RemoteViews(
                context.packageName, R.layout.widget_unread,
            )
            views.setTextViewText(
                R.id.widget_unread_total,
                if (total > 0) "$total belum dibaca" else "Tidak ada pesan baru",
            )
            views.setTextViewText(R.id.widget_unread_lines, lines)
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_unread_root, open)
            manager.updateAppWidget(id, views)
        }
    }
}
