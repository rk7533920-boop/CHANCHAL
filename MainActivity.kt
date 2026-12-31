package app.safety

import android.Manifest.permission.*
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.text.InputType
import android.widget.*

class AlarmActivity : MainActivity() // shows over the lock screen

open class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var shown = -1
    private var editing = false
    private var helping = false
    private var clock: TextView? = null
    private var timing = false
    private var status: TextView? = null
    private fun smsStatus() = prefs.getString("phones", "")!!.split(",").filter { it.isNotEmpty() }
        .mapNotNull { n -> prefs.getString("sms$n", null)?.let { "SMS to …${n.takeLast(4)}: $it" } }.joinToString("\n")
    private fun left() = ((GuardService.endsAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0).toString()
    private val prefs by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val tick = object : Runnable {
        override fun run() { if (shown != visible()) render(); clock?.text = left(); status?.text = smsStatus(); handler.postDelayed(this, 500) }
    }

    private fun visible() = if (!GuardService.covert) GuardService.state
        else if (GuardService.fakeOff) GuardService.OFF else GuardService.ARMED

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i) }

    override fun onResume() {
        super.onResume()
        if (!editing && prefs.contains("duress")) shown = -1 // keep half-typed settings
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

    private fun locked() = getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
    private fun phoneLock(ok: () -> Unit) = BiometricPrompt.Builder(this).setTitle("Enter your phone lock code")
        .setAllowedAuthenticators(BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { ok() }
        })

    private fun render() {
        shown = visible()
        if (this is AlarmActivity && shown != GuardService.COUNTDOWN) { finish(); return }
        // leave the screen when the timer ends or is stopped, so the app is not shown
        if (timing && shown != GuardService.COUNTDOWN) { timing = false; moveTaskToBack(true) }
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
        val secure = locked()
        val setUp = prefs.contains("duress") && (secure || saved("pin").isNotEmpty() || busy)
        if (busy) helping = false
        val helpOpen = helping && setUp
        val settingsOpen = !busy && !helpOpen && (editing || !setUp)
        fun steps(s: String) = text(s, 16f, top = 20)

        add(ImageView(this).apply { setImageResource(R.drawable.logo) }, dp(72), 0, dp(72))
        text("Chanchal", 18f, rose, true)
        text(if (helpOpen) "How it works" else if (settingsOpen) "Set up once" else listOf("Protection is off",
            "You’re protected", "Timer", "Sharing your location")[shown], 28f,
            if (!settingsOpen && !helpOpen && shown == GuardService.ARMED) leaf else ink, true, 16)
        clock = null
        status = null
        if (!settingsOpen && !helpOpen) text("Please Be safe ❤️", 18f, rose, top = 12)

        // duress PIN first; otherwise the phone lock, or the app PIN if the phone has no lock
        fun unlock(pin: EditText, forced: String, real: () -> Unit) {
            val typed = pin.text.toString()
            pin.setText("")
            when {
                typed.isNotEmpty() && typed == saved("duress") -> send(forced)
                typed.isEmpty() && secure -> phoneLock(real)
                !secure && typed == saved("pin") -> real()
                else -> toast("Wrong PIN")
            }
        }

        if (shown == GuardService.COUNTDOWN) { // looks like an ordinary timer
            timing = true
            box.removeAllViews(); box.gravity = android.view.Gravity.CENTER
            clock = TextView(this).apply {
                text = left(); textSize = 96f; setTextColor(ink); gravity = android.view.Gravity.CENTER }.also { add(it) }
            val code = EditText(this).apply {
                hint = "Code"; inputType = secret; gravity = android.view.Gravity.CENTER }
            add(code, dp(56), 32)
            button("Stop") { unlock(code, "DURESS") { send("SAFE") } }
            setContentView(ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg); addView(box) })
            return
        }

        fun turnOn() {
            if (allowed()) send("ARM")
            else askBasic()
        }

        if (helpOpen) {
            steps("""
                1. Tap "Turn on". The screen must say "You’re protected".

                2. To start an alert: tap SOS, press the power button 5 times quickly, or drop the phone.

                3. A plain timer counts down from 30, with a double beep and buzz. To stop it, tap "Stop" and enter your phone lock code (or your app PIN if the phone has no lock). Then nothing is sent.

                4. Otherwise your contacts get your location by SMS, with a live map link and updates for 8 hours. The live map needs mobile data or Wi-Fi.

                5. To stop sharing, open the app and tap "I’m safe". No SMS is sent, so call your contacts yourself.

                What is the duress PIN?
                Use it if someone forces you to stop the alert. Type it in the PIN box and tap the button. The app looks stopped, but your contacts are secretly told you are in danger. Do not use your phone lock code then.
            """.trimIndent())
            button("Back") { helping = false; render() }
        } else if (settingsOpen) {
            val phones = field("Who should get the alert? Up to 3 mobile numbers (10 digits), comma between",
                saved("phones").replace("+91", "").replace(",", ", "), InputType.TYPE_CLASS_PHONE)
            phones.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789+-,; ()")
            val pin = if (secure) null else field(if (saved("pin").isEmpty())
                "Your phone has no lock. Make a PIN to stop alerts" else "PIN to stop alerts (empty keeps it)", "", secret)
            val duress = field(if (saved("duress").isEmpty()) "Duress PIN: a secret code for when you are forced to stop. Not your phone lock code"
                else "Duress PIN (empty keeps it)", "", secret)
            button("Save and turn on", rose) {
                val numbers = phones.text.split(',', ';').map { it.filter(Char::isDigit) }.filter { it.isNotEmpty() }.map {
                    if (it.length == 11 && it.startsWith("0")) it.drop(1)
                    else if (it.length == 12 && it.startsWith("91")) it.drop(2) else it }
                val own = pin?.text?.toString()?.ifEmpty { saved("pin") } ?: saved("pin")
                val forced = duress.text.toString().ifEmpty { saved("duress") }
                if (numbers.isEmpty() || numbers.size > 3 || numbers.any { it.length != 10 || it[0] !in '6'..'9' }) toast("Enter 1 to 3 mobile numbers of 10 digits")
                else if (!secure && own.length < 4) toast("PIN needs 4 digits or more")
                else if (forced.length < 4 || (!secure && forced == own)) toast("Duress PIN needs 4 digits or more, different from your PIN")
                else {
                    prefs.edit().putString("pin", own).putString("duress", forced)
                        .putString("phones", numbers.joinToString(",") { "+91$it" }).remove("note").apply()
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
            val pin = field(if (secure) "PIN (leave empty to use phone lock)" else "Enter PIN", "", secret)
            if (busy) button("I’m safe", leaf) { unlock(pin, "DURESS") { send("SAFE") } }
            else {
                if (shown == GuardService.ARMED) button("Turn off") { unlock(pin, "DURESS_OFF") { send("OFF") } }
                else button("Turn on", leaf) { unlock(pin, "DURESS") { turnOn() } }
                button("How it works") { helping = true; render() }
                button("Settings") { unlock(pin, "DURESS") { editing = true; render() } }
                if (shown == GuardService.ARMED) button("Send test SMS") { send("TEST"); toast("Sending test SMS") }
            }
            status = TextView(this).apply {
                text = smsStatus(); textSize = 14f; setTextColor(ink); gravity = android.view.Gravity.CENTER
            }.also { add(it) }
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
            if (prefs.contains("duress")) send("ARM")
            if (!always()) askAlways() else askBattery()
        }
    }
}
