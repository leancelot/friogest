package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.ExpiryClassifier
import com.example.data.model.MeatBatch
import java.util.Locale

object ExpiryNotificationManager {
    const val CHANNEL_ID = "friogest_expiry_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_expiry_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_expiry_desc)
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showBatchExpiryAlert(
        context: Context,
        batch: MeatBatch,
        thresholdDays: Int
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val title = when (thresholdDays) {
            0 -> "VENCIDO: ${batch.productName} (${batch.internalCode})"
            3 -> "CRÍTICO (≤ 3 dias): ${batch.productName}"
            7 -> "URGENTE (≤ 7 dias): ${batch.productName}"
            15 -> "ATENÇÃO (≤ 15 dias): ${batch.productName}"
            else -> "MONITORAMENTO (≤ 30 dias): ${batch.productName}"
        }

        val qtyDesc = buildString {
            if (batch.weightKg > 0.0) append(String.format(Locale("pt", "BR"), "%.1f kg", batch.weightKg))
            if (batch.boxCount > 0L) {
                if (isNotEmpty()) append(" • ")
                append("${batch.boxCount} cx")
            }
            if (batch.baleCount > 0L) {
                if (isNotEmpty()) append(" • ")
                append("${batch.baleCount} fd")
            }
        }

        val daysLabel = ExpiryClassifier.formatDaysRemaining(batch.expiryDateMillis)
        val dateLabel = ExpiryClassifier.formatDatePtBr(batch.expiryDateMillis)
        val body = "Cód. ${batch.internalCode} • Lote ${batch.lotNumber} • $qtyDesc • $daysLabel ($dateLabel)"

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            batch.id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationId = (batch.id + "_" + thresholdDays).hashCode()
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
        }
    }
}
