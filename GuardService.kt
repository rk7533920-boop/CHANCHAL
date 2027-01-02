package app.safety

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.*
import android.location.*
import android.media.*
import android.os.*
import android.telephony.SmsManager
import org.json.JSONObject
import java.net.*
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class GuardService : Service(), SensorEventListener {
    companion object {
        const val OFF = 0; const val ARMED = 1; const val COUNTDOWN = 2; const val ALERT = 3
        @Volatile var state = OFF
        @Volatile var covert = false // duress: alert runs but the app looks normal
        @Volatile var fakeOff = false
        @Volatile var endsAt = 0L
        const val WAIT = 30_000L
        const val EIGHT_HOURS = 8 * 60 * 60 * 1000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private val net = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("s", MODE_PRIVATE) }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val gps by lazy { getSystemService(LocationManager::class.java) }
    private val notes by lazy { getSystemService(NotificationManager::class.java) }
    private var wake: PowerManager.WakeLock? = null
    
    private var fallStart = 0L
    private var fellAt = -10000L
    private var needFreshSms = false
    private var police = false // only SOS or 5 power presses, never a phone drop
    private var pending = false // first alert waits up to 10 s for a fresh location
    private val first = Runnable { if (pending) { pending = false; warn(); needFreshSms = !fresh(last) } }
    private fun fresh(l: Location?): Boolean = l != null && System.currentTimeMillis() - l.time < 60_000
    private val presses = ArrayDeque<Long>()
    private val power = object : BroadcastReceiver() { // each power press turns the screen on or off
        override fun onReceive(c: Context, i: Intent) {
            val t = SystemClock.elapsedRealtime()
            presses.addLast(t)
            while (t - presses.first() > 5000) presses.removeFirst()
            if (presses.size >= 5) { presses.clear(); countdown(true) }
        }
    }
    private var last: Location? = null
    @Volatile private var gen = 0
    private var code = 0
    private val retry = Any()

    private val waiting = mutableMapOf<Int, Int>() // message id -> parts not yet confirmed
    private val sent = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val id = i.getIntExtra("id", 0)
            val left = waiting[id] ?: return // this message already finished or failed
            val to = i.getStringExtra("to")!!
            if (resultCode != Activity.RESULT_OK) { // any part failed: send the whole message again
                waiting.remove(id); report(to, "Failed")
                val n = i.getIntExtra("tries", 0)
                val g = i.getIntExtra("gen", 0)
                if (n < 30 && g == gen) later { if (g == gen) sendSms(to, i.getStringExtra("text")!!, n + 1) }
            } else if (left == 1) { waiting.remove(id); report(to, "Sent") }
            else waiting[id] = left - 1
        }
    }

    private fun later(f: () -> Unit) { handler.postDelayed(Runnable { f() }, retry, 60_000L) }
    @Volatile private var liveKey = ""
    @Volatile private var pushing = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(sent, IntentFilter("app.safety.SENT"), Context.RECEIVER_NOT_EXPORTED)
        registerReceiver(power, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        prefs.getString("dead", null)?.let { wipe(it) }
        notes.createNotificationChannel(NotificationChannel("on", "Protection", NotificationManager.IMPORTANCE_LOW))
        notes.createNotificationChannel(NotificationChannel("quiet", "Quiet alert", NotificationManager.IMPORTANCE_HIGH)
            .apply { setSound(null, null); enableVibration(false) })
    }

    private fun note(channel: String, title: String): Notification {
        val target = if (channel == "quiet") AlarmActivity::class.java else MainActivity::class.java
        val open = PendingIntent.getActivity(this, 0, Intent(this, target), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, channel).setContentTitle(title)
            .setSmallIcon(if (channel == "quiet") android.R.drawable.ic_lock_idle_alarm else R.drawable.logo_fg).setContentIntent(open).setOngoing(true)
        if (channel == "quiet") b.setFullScreenIntent(open, true).setCategory(Notification.CATEGORY_ALARM)
        if (state == COUNTDOWN && channel == "quiet") b.setWhen(System.currentTimeMillis() + WAIT)
            .setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        return b.build()
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        try {
            startForeground(1, note("on", "CHANCHAL is running"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: SecurityException) { // location permission was taken away
            stopSelf(); return START_NOT_STICKY
        }
        when (i?.action) {
            "TRIGGER" -> { arm(); countdown(true) }
            "SAFE" -> safe()
            "DURESS" -> { arm(); duress(false) }
            "DURESS_OFF" -> { arm(); duress(true) }
            "OFF" -> { if (covert || state == ALERT) safe(); state = OFF; prefs.edit().putBoolean("on", false).apply(); stopSelf() }
            "ARM" -> { if (covert) safe(); arm() }
            "TEST" -> { arm(); if (!covert) numbers().forEach { sendSms(it, "CHANCHAL test message. No emergency.", 30) } }
            else -> arm() // restarted by Android
        }
        return START_STICKY
    }

    private fun arm() {
        if (state != OFF) return
        state = ARMED
        prefs.edit().putBoolean("on", true).apply()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "safety:guard").apply { acquire() }
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME)
        if (prefs.getLong("until", 0) > System.currentTimeMillis()) {
            covert = prefs.getBoolean("covert", false)
            fakeOff = prefs.getBoolean("fakeOff", false)
            liveKey = prefs.getString("liveKey", "")!!; share()
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (state != ARMED) return
        val (x, y, z) = e.values
        val m = sqrt(x * x + y * y + z * z)
        val t = SystemClock.elapsedRealtime()
        if (m < 3f) { if (fallStart == 0L) fallStart = t }
        else { if (fallStart > 0 && t - fallStart > 200) fellAt = t; fallStart = 0 }
        if (m > 25f && t - fellAt < 1000) { fellAt = -10000; countdown() } // fall, then impact
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    // only when the timer runs out: a duress alert calls alert() directly and stays silent
    private val fire = Runnable { alert(); startSiren() }

    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var siren: AudioTrack? = null
    private var oldVolume = -1

    private fun fullVolume() {
        try {
            if (oldVolume < 0) oldVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (e: SecurityException) {}
    }

    private fun restoreVolume() {
        if (oldVolume < 0) return
        try { audio.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) } catch (e: SecurityException) {}
        oldVolume = -1
    }

    // pauses during a call so she can be heard; otherwise volume keys cannot turn it down
    private val keepLoud = object : Runnable {
        override fun run() {
            val inCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
            try { if (inCall) siren?.pause() else { fullVolume(); siren?.play() } } catch (e: IllegalStateException) {}
            handler.postDelayed(this, 500)
        }
    }
    private val sirenEnd = Runnable { stopSiren() }

    private fun startSiren() {
        if (siren != null) return
        val rate = 44100
        var phase = 0.0
        val wave = ShortArray(rate * 2) { i -> // 1 s rising, 1 s falling
            phase += 2 * PI * (700 + 900 * (1 - abs(i.toDouble() / rate - 1))) / rate
            if (sin(phase) >= 0) 32000.toShort() else (-32000).toShort()
        }
        try {
            siren = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(wave.size * 2).build()
                .apply { write(wave, 0, wave.size); setLoopPoints(0, wave.size, -1); play() }
            keepLoud.run()
            handler.postDelayed(sirenEnd, 5 * 60_000L)
        } catch (e: Exception) {}
    }

    private fun stopSiren() {
        handler.removeCallbacks(keepLoud); handler.removeCallbacks(sirenEnd)
        siren?.release(); siren = null
        restoreVolume()
    }

    private fun countdown(manual: Boolean = false) {
        if (state == COUNTDOWN && manual) police = true
        if (state != ARMED) return
        police = manual
        state = COUNTDOWN
        endsAt = SystemClock.elapsedRealtime() + WAIT
        notes.notify(2, note("quiet", "Timer"))
        try { // alarm stream, so it also sounds on silent
            fullVolume()
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1500)
            handler.postDelayed({ tone.release(); if (siren == null) restoreVolume() }, 1800)
        } catch (e: RuntimeException) {}
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 100, 100, 100, 100, 600), -1),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        handler.postDelayed(fire, WAIT)
    }

    private fun quiet() { notes.cancel(2) }

    private fun link(l: Location) = "https://maps.google.com/?q=${l.latitude},${l.longitude}"

    private fun where(l: Location?) = l?.let {
        ((System.currentTimeMillis() - it.time) / 60000).let { age -> link(it) + if (age >= 2) " ($age min old)" else "" }
    } ?: "location not found yet"

    private fun warn() {
        val msg = (if (covert) "DURESS ALERT: I was forced to cancel. Do NOT call or text me. Call 112. "
            else "EMERGENCY ALERT from CHANCHAL. Please call me. ") + where(last)
        sms(msg + liveLine())
        tellPolice()
    }

    // once per alert; never during a duress alert, where a ringing call could expose her
    private fun tellPolice(oldOk: Boolean = false) {
        if (!police || covert) return
        val l = last ?: return
        if (!oldOk && !fresh(l)) return
        val station = nearest(l) ?: return
        police = false
        val to = "+91${station.phone}"
        val text = "EMERGENCY: A woman needs police help. Please call this number. Location: ${where(l)}" + liveLine()
        // landlines (starting 1) cannot take SMS; so the nearest thana with a mobile, and a chowki within 5 km, are texted too
        listOfNotNull(station, nearest(l, sms = true), nearest(l, post = true, max = 5_000f)).distinct()
            .filter { it.phone[0] in '6'..'9' }.forEach { sendSms("+91${it.phone}", text, 0) }
        if (checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) try {
            getSystemService(android.telecom.TelecomManager::class.java)
                .placeCall(android.net.Uri.fromParts("tel", to, null), Bundle())
        } catch (e: SecurityException) {}
    }

    private fun duress(off: Boolean) {
        fakeOff = off
        prefs.edit().putBoolean("fakeOff", off).apply()
        if (covert) return
        covert = true
        stopSiren() // the app must look stopped
        numbers().forEach { prefs.edit().remove("sms$it").apply() }
        handler.removeCallbacks(fire); quiet()
        if (state == ALERT) { if (!pending) warn() } else alert()
        prefs.edit().putBoolean("covert", true).apply()
    }

    private fun alert() {
        quiet()
        prefs.edit().putLong("until", System.currentTimeMillis() + EIGHT_HOURS).apply()
        liveKey = newKey()
        prefs.edit().putString("liveKey", liveKey).apply()
        last = try {
            gps.getProviders(true).mapNotNull { gps.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (e: SecurityException) { null }
        pending = true
        needFreshSms = false
        last?.let(::push)
        share()
        handler.postDelayed(first, 10_000)
    }

    private val onLocation = LocationListener { l ->
        val old = last
        if (old != null && l.time - old.time < 30_000 && l.accuracy > old.accuracy * 2) return@LocationListener
        last = l
        if (pending) { if (fresh(l)) { handler.removeCallbacks(first); first.run() } }
        else if (needFreshSms && fresh(l)) { needFreshSms = false; sms("Current location: ${link(l)}") }
        if (!pending) tellPolice()
        push(l)
    }

    private val noFix = Runnable {
        tellPolice(true) // no fresh fix in 90 s: use the last known place
        if (needFreshSms && last == null)
            sms("Still no location from my phone. It may be switched off or blocked indoors. Please get help to me.")
    }

    private val expire = Runnable {
        val off = fakeOff
        stopSharing()
        if (off) { state = OFF; prefs.edit().putBoolean("on", false).apply(); stopSelf() } // keep what the screen showed
    }

    // every 5 min for the first hour, then every 30 min, to stay under daily SMS limits
    private fun gap() = if (prefs.getLong("until", 0) - System.currentTimeMillis() > EIGHT_HOURS - 3_600_000L) 300_000L else 1_800_000L

    private val update = object : Runnable {
        override fun run() {
            last?.let { sms("Location update: ${where(it)}") }
            handler.postDelayed(this, gap())
        }
    }

    private fun share() {
        state = ALERT
        val providers = mutableListOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        if (Build.VERSION.SDK_INT >= 31) providers.add(0, LocationManager.FUSED_PROVIDER)
        for (p in providers) try {
            if (gps.allProviders.contains(p)) gps.requestLocationUpdates(p, 15_000L, 0f, onLocation, Looper.getMainLooper())
        } catch (e: Exception) {}
        handler.postDelayed(noFix, 90_000L)
        handler.postDelayed(update, gap())
        handler.postDelayed(expire, prefs.getLong("until", 0) - System.currentTimeMillis())
    }

    private fun stopSharing() {
        stopSiren()
        gps.removeUpdates(onLocation); handler.removeCallbacks(expire)
        handler.removeCallbacks(first); pending = false
        handler.removeCallbacks(update); handler.removeCallbacks(noFix); handler.removeCallbacksAndMessages(retry); gen++
        covert = false; fakeOff = false; police = false
        if (liveKey.isNotEmpty()) { prefs.edit().putString("dead", liveKey).apply(); wipe(liveKey); liveKey = "" }
        prefs.edit().remove("until").remove("liveKey").remove("covert").remove("fakeOff").apply()
        state = ARMED
    }

    private fun safe() {
        if (state == COUNTDOWN) { handler.removeCallbacks(fire); quiet(); restoreVolume(); state = ARMED }
        else if (state == ALERT) {
            stopSharing() // no "safe" SMS
        }
    }

    private fun numbers() = prefs.getString("phones", "")!!.split(",").map { it.trim() }
        .filter { it.isNotEmpty() }.distinct().take(3)

    private fun sms(text: String) { numbers().forEach { sendSms(it, text, 0) } }

    private fun report(to: String, result: String) {
        if (covert) return // a silent alert must leave no trace on screen
        val time = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date())
        prefs.edit().putString("sms$to", "$result $time").apply()
    }

    private fun sendSms(to: String, text: String, tries: Int) {
        val id = ++code
        try {
            @Suppress("DEPRECATION") val manager = SmsManager.getDefault()
            val parts = manager.divideMessage(text)
            val results = parts.map {
                val i = Intent("app.safety.SENT").setPackage(packageName).putExtra("id", id)
                    .putExtra("to", to).putExtra("text", text).putExtra("tries", tries).putExtra("gen", gen)
                PendingIntent.getBroadcast(this, ++code, i,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT)
            }
            waiting[id] = parts.size
            report(to, "Sending")
            manager.sendMultipartTextMessage(to, null, parts, ArrayList(results), null)
        } catch (e: Exception) {
            waiting.remove(id); report(to, "Failed")
            val g = gen
            if (tries < 30) later { if (g == gen) sendSms(to, text, tries + 1) }
        }
    }

    private fun liveOn() = DB.isNotBlank() && PAGE.isNotBlank()
    private fun base() = DB.trim().removePrefix("https://").trimEnd('/')
    private fun liveLine() = if (liveOn() && liveKey.isNotEmpty()) "\nLive map: ${PAGE.trim()}#${base()}/$liveKey" else ""
    private fun newKey(): String {
        val r = java.security.SecureRandom()
        return String(CharArray(20) { "abcdefghijklmnopqrstuvwxyz0123456789"[r.nextInt(36)] })
    }

    private fun push(l: Location) {
        if (!liveOn() || liveKey.isEmpty() || pushing) return
        pushing = true
        val key = liveKey
        val body = JSONObject().put("lat", l.latitude).put("lng", l.longitude)
            .put("at", l.time).put("until", prefs.getLong("until", 0)).toString()
        net.execute { call("PUT", key, body); pushing = false }
    }

    private fun wipe(key: String) {
        if (!liveOn()) return
        net.execute {
            if (!call("DELETE", key, null)) handler.postDelayed({ wipe(key) }, 60_000L)
            else if (prefs.getString("dead", "") == key) prefs.edit().remove("dead").apply()
        }
    }

    private fun call(method: String, key: String, body: String?): Boolean = try {
        val c = URL("https://${base()}/live/$key.json").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 10000
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        c.responseCode in 200..299
    } catch (e: Exception) { false }

    override fun onDestroy() {
        state = OFF
        stopSiren()
        sensors.unregisterListener(this); handler.removeCallbacksAndMessages(null)
        gps.removeUpdates(onLocation); quiet()
        wake?.release()
        unregisterReceiver(sent); unregisterReceiver(power)
        super.onDestroy()
    }
}
