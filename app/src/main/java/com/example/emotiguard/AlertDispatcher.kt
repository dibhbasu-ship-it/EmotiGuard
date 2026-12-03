package com.example.emotiguard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Executes rule actions: local alarm sound + vibration, SMS, ntfy push, Telegram message. */
class AlertDispatcher(
    private val ctx: Context,
    private val settings: AppSettings,
    private val log: (String) -> Unit
) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private val vibrator = ctx.getSystemService(Vibrator::class.java)
    private val stopRunnable = Runnable { stopAlarm() }

    fun dispatch(rule: Rule, value: Float) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val msg = "⚠ ${settings.deviceLabel}: ${rule.name} " +
                "(${rule.feature.label} = ${"%.2f".format(value)}${rule.feature.unit}) at $time"
        if (Action.ALARM in rule.actions) main.post { startAlarm() }
        if (Action.SMS in rule.actions) sendSms(msg)
        if (Action.NTFY in rule.actions) io.execute { sendNtfy(rule.name, msg) }
        if (Action.TELEGRAM in rule.actions) io.execute { sendTelegram(msg) }
    }

    // ---------- Local alarm ----------
    fun startAlarm() {
        if (player?.isPlaying == true) { rescheduleStop(); return }
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(ctx, uri)
                isLooping = true
                prepare()
                start()
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))
            rescheduleStop()
        } catch (e: Exception) {
            log("Alarm failed: ${e.message}")
        }
    }

    private fun rescheduleStop() {
        main.removeCallbacks(stopRunnable)
        main.postDelayed(stopRunnable, settings.alarmSeconds * 1000L)
    }

    fun stopAlarm() {
        main.removeCallbacks(stopRunnable)
        player?.run { try { stop() } catch (_: Exception) {}; release() }
        player = null
        vibrator?.cancel()
    }

    // ---------- SMS ----------
    private fun sendSms(msg: String) {
        val numbers = settings.smsNumbers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (numbers.isEmpty()) { log("SMS skipped: no number set"); return }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED) { log("SMS skipped: permission not granted"); return }
        try {
            val sms = smsManager()
            val parts = sms.divideMessage(msg)
            numbers.forEach { sms.sendMultipartTextMessage(it, null, parts, null, null) }
            log("SMS sent to ${numbers.size} number(s)")
        } catch (e: Exception) {
            log("SMS failed: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun smsManager(): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    // ---------- ntfy (free push to any phone running the ntfy app) ----------
    private fun sendNtfy(title: String, msg: String) {
        val topic = settings.ntfyTopic.trim()
        if (topic.isEmpty()) { log("ntfy skipped: no topic set"); return }
        val body = JSONObject()
            .put("topic", topic).put("title", title).put("message", msg)
            .put("priority", 5).put("tags", JSONArray(listOf("warning")))
        val code = postJson(settings.ntfyServer.trimEnd('/'), body)
        log(if (code in 200..299) "ntfy push sent" else "ntfy failed (HTTP $code)")
    }

    // ---------- Telegram bot ----------
    private fun sendTelegram(msg: String) {
        val token = settings.telegramToken.trim(); val chat = settings.telegramChatId.trim()
        if (token.isEmpty() || chat.isEmpty()) { log("Telegram skipped: token/chat id not set"); return }
        val code = postJson("https://api.telegram.org/bot$token/sendMessage",
            JSONObject().put("chat_id", chat).put("text", msg))
        log(if (code in 200..299) "Telegram message sent" else "Telegram failed (HTTP $code)")
    }

    private fun postJson(url: String, json: JSONObject): Int = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 8000; conn.readTimeout = 8000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.outputStream.use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        conn.disconnect()
        code
    } catch (e: Exception) {
        log("Network error: ${e.message}"); -1
    }

    fun shutdown() { stopAlarm(); io.shutdown() }
}
