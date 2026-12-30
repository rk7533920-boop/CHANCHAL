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
        // service was killed: restore it without ending a silent alert
        if (prefs.getBoolean("on", false) && GuardService.state == GuardService.OFF && allowed()) send("RESTORE")
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bg; window.navigationBarColor = bg
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (!prefs.getBoolean("asked", false)) { prefs.edit().putBoolean("asked", true).apply(); askBasic() }
    }

    private val bg = Color.parseColor("#FFF4F1")
    private val ink = Color.parseColor("#3D1F35")
    private val rose = Color.parseColor("#C93A5B")
    private val leaf = Color.parseColor("#2F7A60")
    private val blush = Color.parseColor("#F9DDE1")
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun askBasic() = requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, SEND_SMS, POST_NOTIFICATIONS), 1)
    private fun always() = checkSelfPermission(ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun unrestricted() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    private fun packageUri() = android.net.Uri.parse("package:$packageName")
    private fun askBattery() {
        if (!unrestricted()) startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()))
    }
    private fun askAlways() {
        android.app.AlertDialog.Builder(this).setTitle("Stay on after a restart")
            .setMessage("On the next screen, choose “Allow all the time” for location.")
            .setPositiveButton("Continue") { _, _ -> requestPermissions(arrayOf(ACCESS_BACKGROUND_LOCATION), 2) }
            .setNegativeButton("Not now") { _, _ -> askBattery() }.show()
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

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(32), dp(24), dp(32)) }
        fun add(v: android.view.View, h: Int = -2, top: Int = 12, w: Int = -1) =
            box.addView(v, LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        fun text(s: String, size: Float, color: Int = ink, serif: Boolean = false, top: Int = 8) = add(TextView(this).apply {
            text = s; textSize = size; setTextColor(color); gravity = android.view.Gravity.CENTER
            if (serif) typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
        }, top = top)
        fun field(hint: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).also {
            text(hint, 14f, top = 14)
            it.inputType = type; it.setText(value); it.setTextColor(ink); it.background = round(Color.WHITE, 16)
            it.setPadding(dp(16), 0, dp(16), 0); add(it, dp(52), 6)
        }
        fun saved(key: String) = prefs.getString(key, "")!!
        fun button(s: String, color: Int? = null, f: () -> Unit) = add(Button(this).apply {
            text = s; textSize = 17f; isAllCaps = false; stateListAnimator = null; setOnClickListener { f() }
            background = round(color ?: blush, 28); setTextColor(if (color != null) Color.WHITE else ink)
        }, dp(56))
        val secret = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val setUp = prefs.contains("pin")
        if (busy) helping = false
        val helpOpen = helping && setUp
        val settingsOpen = !busy && !helpOpen && (editing || !setUp)
        fun steps(s: String) = text(s, 16f, top = 20)

        add(ImageView(this).apply { setImageResource(R.drawable.logo) }, dp(72), 0, dp(72))
        text("Chanchal", 18f, rose, true)
        text(if (helpOpen) "How it works" else if (settingsOpen) "Set up once" else listOf("Protection is off",
            "You’re protected", "Sending alert in 10 seconds", "Sharing your location")[shown], 28f,
            if (!settingsOpen && !helpOpen && shown == GuardService.ARMED) leaf else ink, true, 16)
        if (!settingsOpen && !helpOpen && saved("note").isNotEmpty()) add(TextView(this).apply {
            text = "“" + saved("note") + "”"; textSize = 17f; setTextColor(ink); gravity = android.view.Gravity.CENTER
            background = round(blush, 20); setPadding(dp(20), dp(16), dp(20), dp(16))
        }, top = 16)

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
            else askBasic()
        }

        if (helpOpen) {
            steps("""
                1. Tap "Turn on". The screen must say "Protection is ON".

                2. In danger, tap the red SOS button.

                3. A drop, or 5 hard shakes, also starts the alert while protection is ON.

                4. You get 10 seconds. To cancel, enter your PIN and tap "I'm safe".

                5. After 10 seconds your contacts get your location. It is shared for 8 hours.

                6. To stop sharing, enter your PIN and tap "I'm safe".

                7. After a restart, protection comes back once you unlock the phone.
            """.trimIndent())
            button("Back") { helping = false; render() }
        } else if (settingsOpen) {
            if (!setUp) steps("The PIN stops an alert. The duress PIN looks like it stops, but still alerts your people. Remember both.")
            val phones = field("Phone numbers, comma separated", saved("phones"), InputType.TYPE_CLASS_PHONE)
            phones.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789+-,; ()")
            val token = field("Telegram bot token (optional)", saved("token"))
            val chat = field("Telegram group chat ID (optional)", saved("chat"))
            val pin = field(if (setUp) "Current PIN" else "PIN (4 digits or more)", "", secret)
            val newPin = if (setUp) field("New PIN (blank keeps current)", "", secret) else null
            val duress = field("Duress PIN (different from PIN)", saved("duress"), secret)
            val note = field("A note to see every day (optional)", saved("note"))
            button("Save and turn on", rose) {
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
                        .putString("chat", chat.text.toString().trim())
                        .putString("note", note.text.toString().trim()).apply()
                    editing = false
                    turnOn()
                    render()
                }
            }
            if (setUp) button("Back") { editing = false; render() }
        } else {
            if (!busy) add(Button(this).apply {
                text = "SOS"; textSize = 40f; setTextColor(Color.WHITE); stateListAnimator = null
                background = round(rose, 100).apply { setStroke(dp(12), blush) }
                setOnClickListener { if (allowed()) send("TRIGGER") else askBasic() }
            }, dp(184), 24, dp(184))
            val pin = field("Enter PIN", "", secret)
            if (busy) button("I’m safe", leaf) { unlock(pin, "SAFE", "DURESS") }
            else {
                if (shown == GuardService.ARMED) button("Turn off") { unlock(pin, "OFF", "DURESS_OFF") }
                else button("Turn on", leaf) {
                    val typed = pin.text.toString()
                    if (typed.isNotEmpty() && typed == saved("pin")) turnOn()
                    else if (GuardService.covert && typed == saved("duress")) send("DURESS")
                    else toast("Wrong PIN")
                    pin.setText("")
                }
                button("How it works") { helping = true; render() }
                button("Settings") { editing = true; render() }
            }
        }
        if (!busy && !settingsOpen && !helpOpen) {
            val notes = getSystemService(android.app.NotificationManager::class.java)
            fun open(action: String, own: Boolean = true) = startActivity(Intent(action).apply {
                if (own) data = packageUri() })
            fun fix(label: String, f: () -> Unit) = button("Fix: $label", ink, f)
            if (!allowed()) fix("allow location and SMS") { open(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
            else if (!always()) fix("allow location all the time") { askAlways() }
            if (!getSystemService(android.location.LocationManager::class.java).isLocationEnabled)
                fix("turn on phone location") { open(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS, false) }
            if (!unrestricted()) fix("let it run in the background") { askBattery() }
            if (!notes.areNotificationsEnabled()) fix("allow notifications") {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)) }
            if (Build.VERSION.SDK_INT >= 34 && !notes.canUseFullScreenIntent())
                fix("allow lock screen alert") { open(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(box) })
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (code == 2) askBattery()
        else if (!allowed()) toast("Location and SMS permissions are needed")
        else {
            if (prefs.contains("pin")) send("ARM")
            if (!always()) askAlways() else askBattery()
        }
    }
}
