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
    private val amber = Color.parseColor("#FFC15E")
    private val mint = Color.parseColor("#D8ECE3")
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun askBasic() = requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, SEND_SMS, POST_NOTIFICATIONS, android.Manifest.permission.CALL_PHONE), 1)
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

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20)) }
        val center = android.view.Gravity.CENTER
        fun add(v: android.view.View, h: Int = -2, top: Int = 12, w: Int = -1) =
            box.addView(v, LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        fun space() = box.addView(android.view.View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        fun label(s: String, size: Float, color: Int = ink, bold: Boolean = false, g: Int = center) = TextView(this).apply {
            text = s; textSize = size; setTextColor(color); gravity = g
            if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        fun field(hint: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT, inside: Boolean = false) = EditText(this).also {
            if (inside) { it.hint = hint; it.textSize = 14f }
            else add(label(hint, 14f, bold = true, g = android.view.Gravity.START), top = 16)
            it.inputType = type; it.setText(value); it.setTextColor(ink); it.background = round(Color.WHITE, 16)
            it.setPadding(dp(16), 0, dp(16), 0); add(it, dp(52), if (inside) 12 else 6)
        }
        fun saved(key: String) = prefs.getString(key, "")!!
        fun plain(s: String, color: Int, r: Int, size: Float, f: () -> Unit) = Button(this).apply {
            text = s; textSize = size; isAllCaps = false; stateListAnimator = null; setOnClickListener { f() }
            background = round(color, r); setTextColor(ink)
        }
        fun button(s: String, color: Int? = null, f: () -> Unit) = add(plain(s, color ?: blush, 28, 17f, f).apply {
            if (color != null) setTextColor(Color.WHITE) }, dp(56))
        fun row(views: List<android.view.View>, h: Int, gap: Int) = LinearLayout(this).also { line ->
            line.isBaselineAligned = false
            views.forEachIndexed { i, v -> line.addView(v, LinearLayout.LayoutParams(0, h, 1f).apply { if (i > 0) leftMargin = dp(gap) }) }
        }
        val secret = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val secure = locked()
        val setUp = prefs.contains("duress") && (secure || saved("pin").isNotEmpty() || busy)
        if (busy) helping = false
        val helpOpen = helping && setUp
        val settingsOpen = !busy && !helpOpen && (editing || !setUp)
        val home = !settingsOpen && !helpOpen
        clock = null
        status = null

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
            box.gravity = center
            clock = label(left(), 96f).also { add(it) }
            val code = EditText(this).apply {
                hint = "Code"; inputType = secret; gravity = center; background = round(Color.WHITE, 16) }
            add(code, dp(56), 32)
            button("Stop") { unlock(code, "DURESS") { send("SAFE") } }
            setContentView(ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg); addView(box) })
            return
        }

        fun turnOn() {
            if (allowed()) send("ARM")
            else askBasic()
        }

        val head = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, dp(36), dp(36))
        head.addView(label("Chanchal", 18f, rose, true).apply { setPadding(dp(8), 0, 0, 0) })
        if (home) head.addView(label("Please Be safe ❤️", 14f, rose, g = android.view.Gravity.END),
            LinearLayout.LayoutParams(0, -2, 1f))
        add(head, top = 0)
        if (home) add(label(listOf("Protection is off", "You’re protected", "Timer", "Sharing your location")[shown], 22f,
            if (shown == GuardService.OFF) ink else Color.WHITE, true).apply {
            background = round(if (shown == GuardService.OFF) blush else if (shown == GuardService.ARMED) leaf else rose, 18)
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }, top = 16)
        else add(label(if (helpOpen) "How it works" else "Set up once", 28f, bold = true, g = android.view.Gravity.START), top = 16)

        // white card with an amber edge, used for fixes and the duress note
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.LayerDrawable(arrayOf(round(amber, 14), round(Color.WHITE, 14)))
                .apply { setLayerInset(1, dp(6), 0, 0, 0) }
            setPadding(dp(18), dp(10), dp(12), dp(10))
        }
        fun tappable(t: TextView, f: () -> Unit) = t.apply {
            val v = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, v, true)
            setBackgroundResource(v.resourceId); setOnClickListener { f() }
        }

        if (!busy && home) {
            val fixes = card()
            val notes = getSystemService(android.app.NotificationManager::class.java)
            fun open(action: String, own: Boolean = true) = startActivity(Intent(action).apply {
                if (own) data = packageUri() })
            fun fix(s: String, f: () -> Unit) = fixes.addView(tappable(label("Fix: $s  ›", 15f,
                g = android.view.Gravity.CENTER_VERTICAL), f), -1, dp(44))
            if (!allowed()) fix("allow location and SMS") { open(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
            else if (!always()) fix("allow location all the time") { askAlways() }
            if (checkSelfPermission(android.Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
                fix("allow calls to police") { requestPermissions(arrayOf(android.Manifest.permission.CALL_PHONE), 3) }
            if (!getSystemService(android.location.LocationManager::class.java).isLocationEnabled)
                fix("turn on phone location") { open(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS, false) }
            if (!unrestricted()) fix("let it run in the background") { askBattery() }
            if (!notes.areNotificationsEnabled()) fix("allow notifications") {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)) }
            if (Build.VERSION.SDK_INT >= 34 && !notes.canUseFullScreenIntent())
                fix("allow lock screen alert") { open(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }
            if (fixes.childCount > 0) add(fixes)
        }

        if (helpOpen) {
            listOf("Tap \"Turn on\". The screen must say \"You’re protected\".",
                "To start an alert: tap SOS, press the power button 5 times quickly, or drop the phone.",
                "A plain timer counts down from 30, with a loud beep and buzz. To stop it, tap \"Stop\" and enter your phone lock code (or your app PIN if the phone has no lock). Then nothing is sent.",
                "Otherwise a loud siren plays for up to 5 minutes (it pauses during calls) and your contacts get your location by SMS, with a live map link and updates for 8 hours. After SOS or 5 power presses, the nearest listed police station also gets an SMS and a call. The live map needs mobile data or Wi-Fi.",
                "To stop sharing, open the app and tap \"I’m safe\". No SMS is sent, so call your contacts yourself."
            ).forEachIndexed { i, s ->
                val line = LinearLayout(this)
                line.addView(label("${i + 1}", 13f, Color.WHITE, true).apply { background = round(ink, 13) }, dp(26), dp(26))
                line.addView(label(s, 15f, g = android.view.Gravity.START).apply { setPadding(dp(10), 0, 0, 0) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                add(line, top = 14)
            }
            add(card().apply {
                addView(label("What is the duress PIN?", 15f, bold = true, g = android.view.Gravity.START))
                addView(label("Use it if someone forces you to stop the alert. Type it in the PIN box and tap the button. The app looks stopped, but your contacts are secretly told you are in danger. Do not use your phone lock code then.", 15f, g = android.view.Gravity.START))
            }, top = 16)
            button("Back") { helping = false; render() }
        } else if (settingsOpen) {
            val phones = field("Who should get the alert? Up to 3 mobile numbers (10 digits), comma between",
                saved("phones").replace("+91", "").replace(",", ", "), InputType.TYPE_CLASS_PHONE)
            phones.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789+-,; ()")
            val pin = if (secure) null else field(if (saved("pin").isEmpty())
                "Your phone has no lock. Make a PIN to stop alerts" else "PIN to stop alerts (empty keeps it)", "", secret)
            val duress = field(if (saved("duress").isEmpty()) "Duress PIN: a secret code for when you are forced to stop. Not your phone lock code"
                else "Duress PIN (empty keeps it)", "", secret)
            space()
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
            space()
            if (!busy) add(Button(this).apply {
                text = "SOS"; textSize = 44f; setTextColor(Color.WHITE); stateListAnimator = null
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = round(rose, 104).apply { setStroke(dp(18), if (shown == GuardService.ARMED) mint else blush) }
                setOnClickListener { if (allowed()) send("TRIGGER") else askBasic() }
            }, dp(208), 16, dp(208))
            else add(label("Your contacts get live updates\nwhen mobile data or Wi-Fi is on", 16f, bold = true).apply {
                background = round(blush, 24); setPadding(dp(16), dp(40), dp(16), dp(40)) }, top = 16)
            space()
            add(row(listOf(
                plain("☎\nCall 112", Color.WHITE, 18, 14f) { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:112"))) },
                plain("📍\nPolice and pink booths near me", Color.WHITE, 18, 14f) {
                    try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=police"))) }
                    catch (e: android.content.ActivityNotFoundException) { toast("Install Google Maps") }
                }), -1, 10), top = 16)
            val sms = label(smsStatus(), 13f)
            status = sms
            if (busy) add(sms)
            val pin = field(if (secure) "PIN (leave empty to use phone lock)" else "Enter PIN", "", secret, true)
            if (busy) button("I’m safe", leaf) { unlock(pin, "DURESS") { send("SAFE") } }
            else {
                if (shown == GuardService.ARMED) button("Turn off", ink) { unlock(pin, "DURESS_OFF") { send("OFF") } }
                else button("Turn on", leaf) { unlock(pin, "DURESS") { turnOn() } }
                val links = mutableListOf<Pair<String, () -> Unit>>(
                    "How it works" to { helping = true; render() },
                    "Settings" to { unlock(pin, "DURESS") { editing = true; render() } })
                if (shown == GuardService.ARMED) links.add("Send test SMS" to { send("TEST"); toast("Sending test SMS") })
                add(row(links.map { (s, f) -> tappable(label(s, 14f, bold = true), f) }, dp(48), 4), top = 8)
                add(sms, top = 4)
            }
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg); addView(box) })
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (code == 2) askBattery()
        else if (code == 3) render()
        else if (!allowed()) toast("Location and SMS permissions are needed")
        else {
            if (prefs.contains("duress")) send("ARM")
            if (!always()) askAlways() else askBattery()
        }
    }
}
