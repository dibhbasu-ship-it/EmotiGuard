package com.example.emotiguard

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var dispatcher: AlertDispatcher
    private lateinit var edLabel: EditText
    private lateinit var edNtfyServer: EditText
    private lateinit var edNtfyTopic: EditText
    private lateinit var edTgToken: EditText
    private lateinit var edTgChat: EditText
    private lateinit var edAlarmSec: EditText
    private lateinit var edRules: EditText
    private lateinit var txtStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settings = AppSettings(this)
        dispatcher = AlertDispatcher(this, settings) { msg -> runOnUiThread { txtStatus.text = msg } }

        edLabel = findViewById(R.id.edLabel)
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
        edNtfyServer.setText(settings.ntfyServer)
        edNtfyTopic.setText(settings.ntfyTopic)
        edTgToken.setText(settings.telegramToken)
        edTgChat.setText(settings.telegramChatId)
        edAlarmSec.setText(settings.alarmSeconds.toString())
        edRules.setText(settings.rulesJson)

        findViewById<Button>(R.id.btnHelp).setOnClickListener { showHelp() }
        findViewById<Button>(R.id.btnSave).setOnClickListener { if (save()) finish() }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            edRules.setText(Rule.listToJson(Rule.DEFAULTS))
        }
        findViewById<Button>(R.id.btnTest).setOnClickListener {
            if (!save()) return@setOnClickListener
            val acts = mutableSetOf(Action.ALARM)
            if (settings.ntfyTopic.isNotBlank()) acts += Action.NTFY
            if (settings.telegramToken.isNotBlank() && settings.telegramChatId.isNotBlank()) acts += Action.TELEGRAM
            dispatcher.dispatch(Rule("test", "Test alert", Feature.MOUTH_OPEN, Op.GT, 0f, 0, 0, acts), 0f)
            txtStatus.text = "Test sent via: ${acts.joinToString()}"
        }
        findViewById<Button>(R.id.btnStopTest).setOnClickListener { dispatcher.stopAlarm() }
    }

    /** Explains, in plain language, how to write a rule in the JSON editor. */
    private fun showHelp() {
        val msg = """
            An alert is a RULE: "when a facial signal crosses a limit, do something."

            Each rule has these fields:

            • feature — what to watch. One of:
              ${Feature.values().joinToString { it.name }}
            • op — "GT" (greater than) or "LT" (less than).
            • threshold — the limit to cross. Expression signals run 0–1
              (0 = your neutral face after calibration); head angles are in degrees.
            • holdMs — how long the condition must stay true before firing
              (e.g. 2000 = 2 seconds). Stops flicker.
            • cooldownMs — minimum gap between two alerts for this rule
              (e.g. 30000 = 30 seconds).
            • actions — any of: ${Action.values().joinToString { it.name }}
              ALARM = loud sound + vibration; NTFY = push to another phone;
              TELEGRAM = message via your bot.
            • enabled — true or false.

            Example — sound the alarm when the mouth is wide open for 1.5s:

            {
              "name": "Mouth wide open",
              "feature": "MOUTH_OPEN",
              "op": "GT",
              "threshold": 0.6,
              "holdMs": 1500,
              "cooldownMs": 30000,
              "actions": ["ALARM", "NTFY"],
              "enabled": true
            }

            Steps:
            1. Add your rule inside the [ ... ] list (comma-separate rules).
            2. Fill ntfy / Telegram above if you use those actions.
            3. Tap Save, then "Send test alert" to check it.
            4. Tune the threshold while watching the live bars on the main screen.
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("How to create an alert")
            .setMessage(msg)
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun save(): Boolean {
        val parsed = try { Rule.listFromJson(edRules.text.toString()) } catch (e: Exception) {
            txtStatus.text = "Rules JSON error: ${e.message}"; return false
        }
        settings.deviceLabel = edLabel.text.toString().trim()
        settings.ntfyServer = edNtfyServer.text.toString().trim().ifEmpty { "https://ntfy.sh" }
        settings.ntfyTopic = edNtfyTopic.text.toString().trim()
        settings.telegramToken = edTgToken.text.toString().trim()
        settings.telegramChatId = edTgChat.text.toString().trim()
        settings.alarmSeconds = edAlarmSec.text.toString().toIntOrNull()?.coerceIn(1, 600) ?: 10
        settings.rulesJson = Rule.listToJson(parsed)
        txtStatus.text = "Saved ${parsed.size} rules"
        return true
    }

    override fun onDestroy() { super.onDestroy(); dispatcher.shutdown() }
}
