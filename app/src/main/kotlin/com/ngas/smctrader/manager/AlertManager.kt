package com.ngas.smctrader.manager

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ngas.smctrader.R
import com.ngas.smctrader.smc.CHoCHType
import com.ngas.smctrader.smc.CISDType
import com.ngas.smctrader.smc.FVGType
import com.ngas.smctrader.smc.OBType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlertManager(private val context: Context) {

    private val TAG = "AlertManager"
    private var soundPool: SoundPool? = null
    private var soundIds = mutableMapOf<String, Int>()
    private val notificationManager: NotificationManager
    private val CHANNEL_ID = "smc_alerts"
    private var lastAlertTime = mutableMapOf<String, Long>()
    private val MIN_ALERT_INTERVAL_MS = 5000 // Minimum 5 seconds between same type alerts

    init {
        createNotificationChannel()
        initSoundPool()
        loadSounds()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SMC Trading Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for Order Blocks, CHoCH, CISD, FVG formations"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 200, 100, 200)
            }
            notificationManager = context.getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        } else {
            notificationManager = context.getSystemService(NotificationManager::class.java)
        }
    }

    private fun initSoundPool() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            soundPool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(audioAttributes)
                .build()
        } else {
            soundPool = SoundPool(4, android.media.AudioManager.STREAM_NOTIFICATION, 0)
        }

        soundPool?.setOnLoadCompleteListener { _, soundId, status ->
            if (status == 0) {
                soundIds[soundId.toString()] = soundId
            }
        }
    }

    private fun loadSounds() {
        // Note: Sound files need to be placed in res/raw/
        // For now, we'll use system sounds as fallback
        // In production, add these files to res/raw/:
        // ob_bullish.mp3, ob_bearish.mp3, choch.mp3, cisd.mp3, fvg.mp3
        val soundFiles = mapOf(
            "ob_bullish" to R.raw.ob_bullish,
            "ob_bearish" to R.raw.ob_bearish,
            "choch" to R.raw.choch,
            "cisd" to R.raw.cisd,
            "fvg" to R.raw.fvg
        )

        soundFiles.forEach { (name, resId) ->
            soundPool?.load(context, resId, 1)
        }
    }

    private fun playSound(soundName: String) {
        val soundId = soundIds[soundName] ?: return
        soundPool?.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f)
    }

    private fun vibrate() {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(300)
        }
    }

    private fun shouldAlert(alertType: String): Boolean {
        val now = System.currentTimeMillis()
        val lastTime = lastAlertTime[alertType] ?: 0
        if (now - lastTime >= MIN_ALERT_INTERVAL_MS) {
            lastAlertTime[alertType] = now
            return true
        }
        return false
    }

    private fun showNotification(title: String, message: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(title.hashCode(), notification)
    }

    // ============================================================
    // PUBLIC ALERT METHODS
    // ============================================================

    fun playOBAlert(type: OBType, price: Double) {
        val alertKey = "OB_${type.name}"
        if (!shouldAlert(alertKey)) return

        val soundName = when (type) {
            OBType.BULLISH_OB -> "ob_bullish"
            OBType.BEARISH_OB -> "ob_bearish"
        }

        playSound(soundName)
        vibrate()

        val direction = if (type == OBType.BULLISH_OB) "BULLISH" else "BEARISH"
        val title = "New $direction Order Block"
        val message = "Price: ${String.format("%.2f", price)}"
        showNotification(title, message)
    }

    fun playCHoCHAlert(type: CHoCHType, price: Double) {
        val alertKey = "CHoCH_${type.name}"
        if (!shouldAlert(alertKey)) return

        playSound("choch")
        vibrate()

        val direction = if (type == CHoCHType.BULLISH_CHOCH) "BULLISH" else "BEARISH"
        val title = "$direction CHoCH Detected"
        val message = "Break at ${String.format("%.2f", price)}"
        showNotification(title, message)
    }

    fun playCISDAlert(type: CISDType, price: Double) {
        val alertKey = "CISD_${type.name}"
        if (!shouldAlert(alertKey)) return

        playSound("cisd")
        vibrate()

        val direction = if (type == CISDType.BULLISH_CISD) "BULLISH" else "BEARISH"
        val title = "$direction CISD Formation"
        val message = "Trigger: ${String.format("%.2f", price)}"
        showNotification(title, message)
    }

    fun playFVGAlert(type: FVGType, top: Double, bottom: Double) {
        val alertKey = "FVG_${type.name}"
        if (!shouldAlert(alertKey)) return

        playSound("fvg")
        vibrate()

        val direction = if (type == FVGType.BULLISH_FVG) "BULLISH" else "BEARISH"
        val title = "$direction FVG Formed"
        val message = "Zone: ${String.format("%.2f", bottom)} - ${String.format("%.2f", top)}"
        showNotification(title, message)
    }

    fun playTradeAlert(direction: String, entry: Double, sl: Double, tp: Double) {
        val alertKey = "TRADE_$direction"
        if (!shouldAlert(alertKey)) return

        playSound("choch") // Reuse CHoCH sound for trade alerts
        vibrate()

        val title = "$direction Trade Signal"
        val message = "Entry: ${String.format("%.2f", entry)} | SL: ${String.format("%.2f", sl)} | TP: ${String.format("%.2f", tp)}"
        showNotification(title, message)
    }

    fun playSuspensionAlert(reason: String) {
        val alertKey = "SUSPENSION"
        if (!shouldAlert(alertKey)) return

        // Play a distinct sound for suspension
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1))
        } else {
            vibrator.vibrate(longArrayOf(0, 500, 200, 500), -1)
        }

        val title = "Trading Suspended"
        showNotification(title, reason)
    }

    fun playResumeAlert() {
        val title = "Trading Resumed"
        val message = "Auto-trading has been re-enabled"
        showNotification(title, message)
    }

    fun playErrorAlert(error: String) {
        val title = "Trading Error"
        showNotification(title, error)
    }

    fun release() {
        soundPool?.release()
        soundPool = null
        soundIds.clear()
    }
}