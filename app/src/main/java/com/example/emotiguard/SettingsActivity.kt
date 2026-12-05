package com.example.emotiguard

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var dispatcher: AlertDispatcher
    private var billing: BillingManager? = null
    private lateinit var btnPro: Button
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
            "\nOps: GT, LT    Actions: " + availableActions().joinToString { it.name }

        edLabel.setText(settings.deviceLabel)
        edNtfyServer.setText(settings.ntfyServer)
        edNtfyTopic.setText(settings.ntfyTopic)
        edTgToken.setText(settings.telegramToken)
        edTgChat.setText(settings.telegramChatId)
        edAlarmSec.setText(settings.alarmSeconds.toString())
        edRules.setText(settings.rulesJson)

        btnPro = findViewById(R.id.btnPro)
        if (Entitlements.PRO_ENABLED) {
            findViewById<TextView>(R.id.txtProInfo).text =
                "Free: ${Entitlements.FREE_MAX_RULES} active alert, local alarm only. " +
                "Pro: unlimited alerts + online alerts."
            val b = BillingManager(this, settings,
                onProChanged = { runOnUiThread { refreshProUi() } },
                log = { msg -> runOnUiThread { txtStatus.text = msg } })
            billing = b
            b.start()
            refreshProUi()
            btnPro.setOnClickListener {
                if (settings.isPro) { b.restorePurchases(); txtStatus.text = "Pro is active" }
                else if (!b.launchPurchase(this)) txtStatus.text = "Pro not ready yet — try again shortly"
            }
        } else {
            // Pro is switched off: no Pro UI, no online-alert settings, no billing.
            findViewById<View>(R.id.proSection).visibility = View.GONE
            findViewById<View>(R.id.onlineSection).visibility = View.GONE
        }

        findViewById<Button>(R.id.btnHelp).setOnClickListener { showHelp() }
        findViewById<Button>(R.id.btnSave).setOnClickListener { if (save()) finish() }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            edRules.setText(Rule.listToJson(Rule.DEFAULTS))
        }
        findViewById<Button>(R.id.btnTest).setOnClickListener {
            if (!save()) return@setOnClickListener
            val pro = Entitlements.hasPro(settings)
            val acts = mutableSetOf(Action.ALARM)
            if (pro) {
                if (settings.ntfyTopic.isNotBlank()) acts += Action.NTFY
                if (settings.telegramToken.isNotBlank() && settings.telegramChatId.isNotBlank()) acts += Action.TELEGRAM
            }
            dispatcher.dispatch(Rule("test", "Test alert", Feature.MOUTH_OPEN, Op.GT, 0f, 0, 0, acts), 0f)
            txtStatus.text = when {
                pro -> "Test sent via: ${acts.joinToString()}"
                Entitlements.PRO_ENABLED -> "Test sent (alarm). Online alerts are a Pro feature."
                else -> "Test alarm sent"
            }
        }
        findViewById<Button>(R.id.btnStopTest).setOnClickListener { dispatcher.stopAlarm() }
    }

    /** Actions the current tier can use: alarm only unless Pro is on and owned. */
    private fun availableActions(): List<Action> =
        if (Entitlements.hasPro(settings)) Action.values().toList() else listOf(Action.ALARM)

    private fun refreshProUi() {
        if (settings.isPro) {
            btnPro.text = "✓ Facedynamics Pro (active)"
        } else {
            val price = billing?.priceText
            btnPro.text = if (price != null) "Unlock Pro — $price" else "Unlock Pro"
        }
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
            ${actionsHelp()}
            • enabled — true or false.

            Example — sound the alarm when the mouth is wide open for 1.5s:

            {
              "name": "Mouth wide open",
              "feature": "MOUTH_OPEN",
              "op": "GT",
              "threshold": 0.6,
              "holdMs": 1500,
              "cooldownMs": 30000,
              "actions": ${exampleActions()},
              "enabled": true
            }

            Steps:
            1. Put your rule inside the [ ... ] list.
            2. Tap Save, then "Send test alert" to check it.
            3. Tune the threshold while watching the live bars on the main screen.

            ${limitHelp()}
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("How to create an alert")
            .setMessage(msg)
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun actionsHelp(): String =
        if (Entitlements.hasPro(settings))
            "• actions — any of: ALARM, NTFY, TELEGRAM\n" +
            "  ALARM = loud sound + vibration; NTFY = push to another phone;\n" +
            "  TELEGRAM = message via your bot."
        else "• actions — [\"ALARM\"] (loud sound + vibration)."

    private fun exampleActions(): String =
        if (Entitlements.hasPro(settings)) "[\"ALARM\", \"NTFY\"]" else "[\"ALARM\"]"

    private fun limitHelp(): String = when {
        Entitlements.hasPro(settings) -> "Pro: unlimited active alerts."
        Entitlements.PRO_ENABLED ->
            "Free: ${Entitlements.FREE_MAX_RULES} active alert, local ALARM only. " +
            "Pro unlocks unlimited alerts + online alerts."
        else ->
            "You can have ${Entitlements.FREE_MAX_RULES} active alert at a time. " +
            "If several rules are enabled, only the first one runs."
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

    override fun onDestroy() { super.onDestroy(); dispatcher.shutdown(); billing?.end() }
}
