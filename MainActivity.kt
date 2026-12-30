package app.safety

import android.Manifest.permission.*
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.*
import android.text.InputType
import android.widget.*

class AlarmActivity : MainActivity() // shows over the lock screen

open class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var shown = -1
    private var editing = false
    private var helping = false
    private val prefs by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val tick = object : Runnable {
        override fun run() { if (shown != visible()) render(); handler.postDelayed(this, 500) }
    }

    private fun visible() = if (!GuardService.covert) GuardService.state
        else if (GuardService.fakeOff) GuardService.OFF else GuardService.ARMED

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i) }

    override fun onResume() {
        super.onResume()
        if (!editing && prefs.contains("pin")) shown = -1 // keep half-typed settings
        handler.post(tick)
        if (intent.getBooleanExtra("arm", false)) { // tapped the restart reminder
            intent.removeExtra("arm")
            getSystemService(android.app.NotificationManager::class.java).cancel(3)
            // never ARM a running service: that would end a silent alert without a PIN
            if (GuardService.state == GuardService.OFF && allowed() && prefs.contains("pin")) send("ARM")
        }
    }
    override fun onPause() { super.onPause(); handler.removeCallbacks(tick) }

    private fun send(action: String) =
        startForegroundService(Intent(this, GuardService::class.java).setAction(action))

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun allowed() = listOf(ACCESS_FINE_LOCATION, SEND_SMS)
        .all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun render() {
        shown = visible()
        if (this is AlarmActivity && shown < GuardService.COUNTDOWN) { finish(); return }
        val busy = shown >= GuardService.COUNTDOWN

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(64, 128, 64, 64) }
        fun text(s: String, size: Float) = box.addView(TextView(this).apply {
            text = s; textSize = size; gravity = android.view.Gravity.CENTER; setPadding(0, 16, 0, 32)
        })
        fun field(hint: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).also {
            it.hint = hint; it.inputType = type; it.setText(value); box.addView(it)
        }
        fun saved(key: String) = prefs.getString(key, "")!!
        fun button(s: String, color: Int? = null, f: () -> Unit) = box.addView(Button(this).apply {
            text = s; textSize = 20f; isAllCaps = false; setOnClickListener { f() }
            if (color != null) { backgroundTintList = ColorStateList.valueOf(color); setTextColor(Color.WHITE) }
        })
        val secret = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val red = Color.rgb(198, 40, 40)
        val setUp = prefs.contains("pin")
        if (busy) helping = false
        val helpOpen = helping && setUp
        val settingsOpen = !busy && !helpOpen && (editing || !setUp)
        fun steps(s: String) = box.addView(TextView(this).apply {
            text = s; textSize = 17f; setPadding(0, 0, 0, 32)
        })

        text("CHANCHAL", 16f)
        text(if (helpOpen) "How to use" else if (settingsOpen) "Settings" else listOf("Protection is OFF", "Protection is ON",
            "Alert in 10 seconds", "Sharing your location")[shown], 28f)

        fun unlock(pin: EditText, real: String, forced: String) {
            val typed = pin.text.toString()
            when {
                typed.isNotEmpty() && typed == saved("pin") -> send(real)
                typed.isNotEmpty() && typed == saved("duress") -> send(forced)
                else -> toast("Wrong PIN")
            }
            pin.setText("")
        }

        fun turnOn() {
            if (allowed()) send("ARM")
            else requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, SEND_SMS, POST_NOTIFICATIONS), 1)
        }

        if (helpOpen) {
            steps("""
                1. Tap "Turn on". The screen must say "Protection is ON".

                2. In danger, tap the red SOS button.

                3. A drop, or 5 hard shakes, also starts the alert while protection is ON.

                4. You get 10 seconds. To cancel, enter your PIN and tap "I'm safe".

                5. After 10 seconds your contacts get your location. It is shared for 8 hours.

                6. To stop sharing, enter your PIN and tap "I'm safe".

                7. After the phone restarts, open this app and turn it on again.
            """.trimIndent())
            button("Back") { helping = false; render() }
        } else if (settingsOpen) {
            if (!setUp) steps("""
                Set up in 5 steps:

                1. Type your contacts' numbers with country code (+91...). Put a comma between them.

                2. Telegram is optional. Leave both Telegram boxes empty to use SMS only.

                3. Choose a PIN. It cancels an alert or turns protection off.

                4. Choose a different duress PIN. Use it if someone forces you to stop. The app looks stopped, but your contacts still get the alert.

                5. Tap "Save and turn on" and allow everything.

                Then in phone settings, set this app's battery use to "Unrestricted" and choose a SIM for SMS.

                If SMS is blocked: Settings > Apps > CHANCHAL > menu > Allow restricted settings.

                Remember step 4. It is shown only this time.
            """.trimIndent())
            val phones = field("Phone numbers, comma separated", saved("phones"), InputType.TYPE_CLASS_PHONE)
            phones.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789+-,; ()")
            val token = field("Telegram bot token (optional)", saved("token"))
            val chat = field("Telegram group chat ID (optional)", saved("chat"))
            val pin = field(if (setUp) "Current PIN" else "PIN (4 digits or more)", "", secret)
            val newPin = if (setUp) field("New PIN (blank keeps current)", "", secret) else null
            val duress = field("Duress PIN (different from PIN)", saved("duress"), secret)
            button("Save and turn on") {
                val typed = pin.text.toString()
                val next = newPin?.text?.toString()?.ifEmpty { typed } ?: typed
                val forced = duress.text.toString()
                val numbers = phones.text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                if (numbers.isEmpty() || numbers.any { n -> n.count { it.isDigit() } < 3 }) toast("Enter at least one phone number")
                else if (setUp && typed != saved("pin")) toast("Wrong PIN")
                else if (next.length < 4) toast("PIN needs 4 digits or more")
                else if (forced.length < 4 || forced == next) toast("Set a different duress PIN of 4 digits or more")
                else {
                    prefs.edit().putString("pin", next).putString("duress", forced)
                        .putString("phones", numbers.joinToString(","))
                        .putString("token", token.text.toString().trim())
                        .putString("chat", chat.text.toString().trim()).apply()
                    editing = false
                    turnOn()
                    render()
                }
            }
            if (setUp) button("Back") { editing = false; render() }
        } else {
            val pin = field("Enter PIN", "", secret)
            if (busy) button("I'm safe") { unlock(pin, "SAFE", "DURESS") }
            else {
                if (shown == GuardService.ARMED) button("Turn off") { unlock(pin, "OFF", "DURESS_OFF") }
                else button("Turn on") {
                    val typed = pin.text.toString()
                    if (typed.isNotEmpty() && typed == saved("pin")) turnOn()
                    else if (GuardService.covert && typed == saved("duress")) send("DURESS")
                    else toast("Wrong PIN")
                    pin.setText("")
                }
                if (allowed()) button("SOS", red) { send("TRIGGER") }
                else button("Allow location and SMS") {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                }
                button("How to use") { helping = true; render() }
                button("Settings") { editing = true; render() }
            }
        }
        if (!busy) {
            val notes = getSystemService(android.app.NotificationManager::class.java)
            fun settings(label: String, action: String) = button(label) {
                startActivity(Intent(action).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    .apply { if (action.endsWith("FULL_SCREEN_INTENT")) data = android.net.Uri.parse("package:$packageName") })
            }
            if (!notes.areNotificationsEnabled())
                settings("Allow notifications", android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            if (Build.VERSION.SDK_INT >= 34 && !notes.canUseFullScreenIntent())
                settings("Allow lock screen alert", android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (allowed()) send("ARM") else toast("Location and SMS permissions are needed")
    }
}
