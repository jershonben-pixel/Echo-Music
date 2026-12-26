package echo.music.iad1tya.voice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R

/** Avisa alarmas y recordatorios puestos por voz en DJ Capuchino Music. */
class VoiceAlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val title = intent?.getStringExtra(EXTRA_TITLE) ?: "🔔 DJ Capuchino"
    val body = intent?.getStringExtra(EXTRA_BODY) ?: "Tu aviso de DJ Capuchino."
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      manager.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Avisos de DJ Capuchino", NotificationManager.IMPORTANCE_HIGH)
          .apply { description = "Temporizadores, alarmas y recordatorios por voz" },
      )
    }
    val openIntent = PendingIntent.getActivity(
      context, 11, Intent(context, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setContentIntent(openIntent)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .build()
    runCatching {
      manager.notify((System.currentTimeMillis() % 100000).toInt() + 5000, notification)
    }
    runCatching {
      val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
      tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1200)
      Handler(Looper.getMainLooper()).postDelayed({ runCatching { tone.release() } }, 1500L)
    }
  }

  companion object {
    private const val CHANNEL_ID = "dj_voice_alerts"
    const val EXTRA_TITLE = "dj_voice_title"
    const val EXTRA_BODY = "dj_voice_body"
  }
}
