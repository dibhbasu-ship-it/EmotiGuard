package com.example.emotiguard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var dispatcher: AlertDispatcher
    private lateinit var edLabel: EditText
    private lateinit var edSms: EditText
    private lateinit var edNtfyServer: EditText
    private lateinit var edNtfyTopic: EditText
    private lateinit var edTgToken: EditText
    private lateinit var edTgChat: EditText
    private lateinit var edAlarmSec: EditText
    private lateinit var edRules: EditText
    private lateinit var txtStatus: TextView

    private val smsPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Toast.makeText(this, "SMS alerts need the SMS permission", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settings = AppSettings(this)
        dispatcher = AlertDispatcher(this, settings) { msg -> runOnUiThread { txtStatus.text = msg } }

        edLabel = findViewById(R.id.edLabel)
        edSms = findViewById(R.id.edSms)
        edNtfyServer = findViewById(R.id.edNtfyServer)
        edNtfyTopic = findViewById(R.id.edNtfyTopic)
        edTgToken = findViewById(R.id.edTgToken)
        edTgChat = findViewById(R.id.edTgChat)
        edAlarmSec = findViewById(R.id.edAlarmSec)
        edRules = findViewById(R.id.edRules)
        txtStatus = findViewById(R.id.txtStatus)
        findViewById<TextView>(R.id.txtFeatures).text =
            "Features: " + Feature.values().joinToString { it.name } +
            "\nOps: GT, LT    Actions: " + Action.values().joinToString { it.name }

        edLabel.setText(settings.deviceLabel)
        edSms.setText(settings.smsNumbers)
        edNtfyServer.setText(settings.ntfyServer)
        edNtfyTopic.setText(settings.ntfyTopic)
        edTgToken.setText(settings.telegramToken)
        edTgChat.setText(settings.telegramChatId)
        edAlarmSec.setText(settings.alarmSeconds.toString())
        edRules.setText(settings.rulesJson)

        findViewById<Button>(R.id.btnSave).setOnClickListener { if (save()) finish() }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            edRules.setText(Rule.listToJson(Rule.DEFAULTS))
        }
        findViewById<Button>(R.id.btnTest).setOnClickListener {
            if (!save()) return@setOnClickListener
            val acts = mutableSetOf(Action.ALARM)
            if (settings.smsNumbers.isNotBlank()) acts += Action.SMS
            if (settings.ntfyTopic.isNotBlank()) acts += Action.NTFY
            if (settings.telegramToken.isNotBlank() && settings.telegramChatId.isNotBlank()) acts += Action.TELEGRAM
            dispatcher.dispatch(Rule("test", "Test alert", Feature.DISTRESS, Op.GT, 0f, 0, 0, acts), 0f)
            txtStatus.text = "Test sent via: ${acts.joinToString()}"
        }
        findViewById<Button>(R.id.btnStopTest).setOnClickListener { dispatcher.stopAlarm() }
    }

    private fun save(): Boolean {
        val parsed = try { Rule.listFromJson(edRules.text.toString()) } catch (e: Exception) {
            txtStatus.text = "Rules JSON error: ${e.message}"; return false
        }
        settings.deviceLabel = edLabel.text.toString().trim()
        settings.smsNumbers = edSms.text.toString().trim()
        settings.ntfyServer = edNtfyServer.text.toString().trim().ifEmpty { "https://ntfy.sh" }
        settings.ntfyTopic = edNtfyTopic.text.toString().trim()
        settings.telegramToken = edTgToken.text.toString().trim()
        settings.telegramChatId = edTgChat.text.toString().trim()
        settings.alarmSeconds = edAlarmSec.text.toString().toIntOrNull()?.coerceIn(1, 600) ?: 10
        settings.rulesJson = Rule.listToJson(parsed)

        if (settings.smsNumbers.isNotBlank() &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED
        ) smsPerm.launch(Manifest.permission.SEND_SMS)
        txtStatus.text = "Saved ${parsed.size} rules"
        return true
    }

    override fun onDestroy() { super.onDestroy(); dispatcher.shutdown() }
}
