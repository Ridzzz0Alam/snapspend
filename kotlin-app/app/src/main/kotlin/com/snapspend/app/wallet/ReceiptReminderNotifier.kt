package com.snapspend.app.wallet

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.snapspend.app.R
import com.snapspend.app.dailytotal.DailyTotalNotifier
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.ui.components.storeLogoRes
import com.snapspend.core.misc.storeVisual

/** "650 Ft at TEDi. No receipt yet." in Android's notification shade (D153). One per payment. */
object ReceiptReminderNotifier {
    internal const val CHANNEL_ID = "receipt_reminder"
    internal const val NOTIFICATION_ID = 2331
    private const val EXAMPLE = "example"
    private const val ICON_PX = 192

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Payments without a receipt", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "10 minutes after a Google Wallet payment, if it has no receipt"
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun post(
        context: Context,
        payment: WalletExpense,
    ) {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("snapspend:///?receipt=${payment.id}"))
        val noReceipt =
            Intent(context, ReceiptReminderReceiver::class.java)
                .setAction(ReceiptReminderReceiver.ACTION_NO_RECEIPT)
                // In the data, so each payment has its own button.
                .setData(Uri.parse("snapspend:///?receipt=${payment.id}"))
        val button = PendingIntent.getBroadcast(context, 0, noReceipt, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        show(context, payment.id, payment.store, payment.total, open) { addAction(0, "No receipt", button) }
    }

    /** From Settings: the newest payment that waits for a receipt, or a made up one. */
    fun postExample(
        context: Context,
        db: SnapSpendDatabase,
    ) {
        val waiting = listNeedsReceipt(db).firstOrNull()
        if (waiting != null) {
            post(context, waiting)
        } else {
            show(context, EXAMPLE, "TESCO", 1_290, Intent(Intent.ACTION_VIEW, Uri.parse("snapspend:///"))) {}
        }
    }

    private fun show(
        context: Context,
        tag: String,
        store: String,
        total: Long,
        open: Intent,
        extra: NotificationCompat.Builder.() -> Unit,
    ) {
        ensureChannel(context)
        open.setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val tap =
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.snapspend_ic_receipt)
                .setLargeIcon(storeIcon(context, store))
                .setColor(0xFF2F6FED.toInt())
                // A payment in another currency has no forint amount yet.
                .setContentTitle(if (total > 0) "${DailyTotalNotifier.formatFt(total)} at $store" else store)
                .setContentText("No receipt yet. Tap to add it.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .apply(extra)
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(tag, NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Notification permission withdrawn (Android 13+).
        }
    }

    fun cancel(
        context: Context,
        id: String,
    ) {
        NotificationManagerCompat.from(context).cancel(id, NOTIFICATION_ID)
    }

    /** Takes away notifications of payments that got their receipt, or "No receipt", in the app. */
    fun cancelHandled(
        context: Context,
        db: SnapSpendDatabase,
    ) {
        val shown =
            context
                .getSystemService(NotificationManager::class.java)
                ?.activeNotifications
                .orEmpty()
                .filter { it.id == NOTIFICATION_ID && it.tag != EXAMPLE }
        if (shown.isEmpty()) return
        val waiting = listNeedsReceipt(db).map { it.id }.toSet()
        for (n in shown) if (n.tag !in waiting) cancel(context, n.tag ?: continue)
    }

    /** The store's logo, or its initials, in a circle, as in the app (D152). */
    private fun storeIcon(
        context: Context,
        store: String,
    ): Bitmap {
        val visual = storeVisual(store)
        val icon = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        val half = ICON_PX / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val logo = visual.logo?.let { BitmapFactory.decodeResource(context.resources, storeLogoRes(it)) }
        if (logo != null) {
            val square = Bitmap.createScaledBitmap(logo, ICON_PX, ICON_PX, true)
            paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            canvas.drawCircle(half, half, half, paint)
            return icon
        }
        paint.color = Color.parseColor(visual.color)
        canvas.drawCircle(half, half, half, paint)
        paint.color = Color.WHITE
        paint.textSize = ICON_PX * 0.4f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(visual.initials, half, half - (paint.ascent() + paint.descent()) / 2, paint)
        return icon
    }
}
