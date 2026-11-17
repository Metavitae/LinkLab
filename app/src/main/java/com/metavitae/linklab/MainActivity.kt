package com.metavitae.linklab

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.kithe.link.Health
import com.kithe.link.LinkKind
import com.kithe.link.Role

/** One screen: who this phone is, which links, start, what is alive, the tests, the newest events. */
class MainActivity : ComponentActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var roleChips: List<Button>
    private lateinit var linkChips: Map<LinkKind, Button>
    private lateinit var viaChips: List<Pair<LinkKind?, Button>>
    private var via: LinkKind? = null
    private lateinit var warnBox: LinearLayout
    private lateinit var warnText: TextView
    private lateinit var btButton: Button
    private lateinit var stateText: TextView
    private lateinit var linksText: TextView
    private lateinit var peersText: TextView
    private lateinit var resultText: TextView
    private lateinit var eventsText: TextView
    private lateinit var markButton: Button
    private lateinit var pageButton: Button
    private lateinit var pageText: TextView
    private var startAfterAsk = false

    private fun dp(v: Int) = Hud.dpi(this, v)

    @SuppressLint("SetTextI18n")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Lab.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Hud.VOID; window.navigationBarColor = Hud.VOID
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(28)) }
        val scroll = ScrollView(this).apply { background = Hud.ground(this@MainActivity); addView(col); isFillViewport = true }
        setContentView(scroll)

        col.addView(Hud.header(this, "KITHE LINK · TEST TOOL · NOT A PRODUCT", "Link Lab"))
        col.addView(Hud.text(this, "Tests every way two phones can talk with no internet, in Nightlife's order: 1 the MC phone's own network, 2 the venue's Wi-Fi, 3 Bluetooth. Wi-Fi Direct is an extra.", 13f, Hud.DIM), Hud.lp(c = this, top = 8))

        col.addView(Hud.lab(this, "This phone is"), Hud.lp(c = this, top = 18))
        roleChips = listOf(Role.HOST to "HOST · MC PHONE", Role.GUEST to "GUEST").map { (r, t) -> Hud.chip(this, t, Lab.role == r) { Lab.role = r; paintChips() }.apply { minHeight = dp(54) } }
        col.addView(Hud.row(this, *roleChips.toTypedArray(), gap = 8), Hud.lp(c = this, top = 6))

        col.addView(Hud.lab(this, "Links to use · same on both phones"), Hud.lp(c = this, top = 16))
        linkChips = linkedMapOf(LinkKind.ANCHOR to "1 · OWN NETWORK", LinkKind.VENUE_WIFI to "2 · VENUE WI-FI", LinkKind.BLUETOOTH to "3 · BLUETOOTH", LinkKind.WIFI_DIRECT to "WI-FI DIRECT")
            .mapValues { (k, t) -> Hud.chip(this, t, k in Lab.enabled) { if (k in Lab.enabled) Lab.enabled.remove(k) else Lab.enabled.add(k); paintChips() }.apply { minHeight = dp(52); textSize = 12f } }
        val lc = linkChips.values.toList()
        col.addView(Hud.row(this, lc[0], lc[1], gap = 8), Hud.lp(c = this, top = 6))
        col.addView(Hud.row(this, lc[2], lc[3], gap = 8), Hud.lp(c = this, top = 8))

        col.addView(Hud.row(this, Hud.act(this, "START") { askThenStart() }, Hud.ghost(this, "STOP") { Lab.stop(); refresh() }.apply { minHeight = dp(60) }, gap = 8), Hud.lp(c = this, top = 16))

        warnBox = Hud.panel(this).apply { background = Hud.Glass(this@MainActivity, Hud.RISK, 0x33FF4D5E, 9f) }
        warnText = Hud.text(this, "", 14f, Hud.INK, true)
        btButton = Hud.ghost(this, "TURN ON BLUETOOTH") { turnOnBluetooth() }
        warnBox.addView(warnText); warnBox.addView(btButton, Hud.lp(c = this, top = 8))
        col.addView(warnBox, Hud.lp(c = this, top = 12))

        markButton = Hud.act(this, "MARK · TAP WHEN THE SIGNAL STOPS") { Lab.mark(); markButton.text = "MARKED ${Lab.marks} · TAP AGAIN AT THE NEXT SPOT" }.apply { minHeight = dp(84); textSize = 16f }
        col.addView(markButton, Hud.lp(c = this, top = 12))

        val live = Hud.panel(this)
        stateText = Hud.text(this, "", 14f, Hud.OK, true)
        linksText = Hud.text(this, "", 13f, Hud.INK).apply { typeface = Hud.mono(this@MainActivity) }
        peersText = Hud.text(this, "", 14f, Hud.INK)
        live.addView(stateText)
        live.addView(Hud.lab(this, "Links"), Hud.lp(c = this, top = 10)); live.addView(linksText, Hud.lp(c = this, top = 4))
        live.addView(Hud.lab(this, "Phones heard"), Hud.lp(c = this, top = 10)); live.addView(peersText, Hud.lp(c = this, top = 4))
        col.addView(live, Hud.lp(c = this, top = 12))

        val tests = Hud.panel(this)
        tests.addView(Hud.lab(this, "Tests · run on the host · send on"))
        viaChips = listOf<Pair<LinkKind?, String>>(null to "AUTO", LinkKind.ANCHOR to "1", LinkKind.VENUE_WIFI to "2", LinkKind.BLUETOOTH to "3", LinkKind.WIFI_DIRECT to "WD")
            .map { (k, t) -> k to Hud.chip(this, t, k == via) { via = k; paintChips() } }
        tests.addView(Hud.row(this, *viaChips.map { it.second }.toTypedArray(), gap = 6), Hud.lp(c = this, top = 6))
        tests.addView(Hud.act(this, "RACE · 15 A SECOND · 30 S") { resultText.text = Lab.race(15, 30, 300, via) }.apply { textSize = 15f }, Hud.lp(c = this, top = 10))
        tests.addView(Hud.ghost(this, "SMALL MESSAGES · 1 A SECOND · 30 S") { resultText.text = Lab.race(1, 30, 40, via) }, Hud.lp(c = this, top = 8))
        tests.addView(Hud.row(this,
            Hud.ghost(this, "DROP OWN NETWORK") { Lab.link?.setOwnNetwork(false); Lab.log(LinkKind.ANCHOR, "host dropped its own network (test)") },
            Hud.ghost(this, "BRING IT BACK") { Lab.link?.setOwnNetwork(true); Lab.log(LinkKind.ANCHOR, "host brings its own network back (test)") }, gap = 8), Hud.lp(c = this, top = 8))
        tests.addView(Hud.lab(this, "Relay · on the GUEST (a fight's anchor)"), Hud.lp(c = this, top = 14))
        tests.addView(Hud.row(this,
            Hud.ghost(this, "RESULT · WARM") { resultText.text = Lab.result(this, false) },
            Hud.ghost(this, "RESULT · COLD") { resultText.text = Lab.result(this, true) }, gap = 8), Hud.lp(c = this, top = 6))
        resultText = Hud.text(this, "", 13f, Hud.ACT)
        tests.addView(resultText, Hud.lp(c = this, top = 10))
        col.addView(tests, Hud.lp(c = this, top = 12))

        val page = Hud.panel(this)
        page.addView(Hud.lab(this, "Broadcast page · Nightlife proof"))
        page.addView(Hud.text(this, "This phone serves ONE web page for every game. Any phone or laptop on the same Wi-Fi opens the link below in a browser. Two fake games, SIX SUNS GP live (read-only), one saved SSGP race, a vote button.", 13f, Hud.DIM), Hud.lp(c = this, top = 6))
        pageButton = Hud.act(this, "START THE PAGE") { if (Broadcast.stage == null) Broadcast.start(this) else Broadcast.stop(); refresh() }
        page.addView(pageButton, Hud.lp(c = this, top = 10))
        pageText = Hud.text(this, "", 13f, Hud.INK).apply { typeface = Hud.mono(this@MainActivity); setTextIsSelectable(true) }
        page.addView(pageText, Hud.lp(c = this, top = 8))
        col.addView(page, Hud.lp(c = this, top = 12))

        col.addView(Hud.lab(this, "Newest events"), Hud.lp(c = this, top = 16))
        eventsText = Hud.text(this, "", 12f, Hud.DIM).apply { typeface = Hud.mono(this@MainActivity) }
        col.addView(eventsText, Hud.lp(c = this, top = 6))
        col.addView(Hud.text(this, "How to read it: a link is ALIVE while the other phone was heard on it in the last 1.5 s. AUTO always sends on the first alive link in the order, falls back by itself when it dies and climbs back when a better one returns. Logs: Android/data/com.metavitae.linklab/files/logs.", 12f, Hud.DIM), Hud.lp(c = this, top = 14))

        paintChips()
        ui.post(refresher)
    }

    private fun paintChips() {
        roleChips.forEachIndexed { i, b -> Hud.setOn(b, Lab.role == listOf(Role.HOST, Role.GUEST)[i]) }
        linkChips.forEach { (k, b) -> Hud.setOn(b, k in Lab.enabled) }
        viaChips.forEach { (k, b) -> Hud.setOn(b, k == via) }
    }

    private fun askThenStart() {
        val miss = Health.missingPermissions(this)
        if (miss.isNotEmpty()) {
            Lab.log(null, "asking Android for: " + miss.joinToString { it.substringAfterLast('.') })
            startAfterAsk = true
            requestPermissions(miss.toTypedArray(), 7)
        } else { Lab.start(this); refresh() }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        Lab.log(null, "permissions: " + perms.indices.joinToString { perms[it].substringAfterLast('.') + "=" + (if (res.getOrNull(it) == 0) "yes" else "no") })
        if (startAfterAsk) { startAfterAsk = false; Lab.start(this); refresh() }
    }

    @SuppressLint("MissingPermission")
    private fun turnOnBluetooth() {
        Lab.log(LinkKind.BLUETOOTH, "asking Android to turn Bluetooth on")
        try { @Suppress("DEPRECATION") startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        catch (e: Exception) { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }

    private val refresher = object : Runnable { override fun run() { refresh(); ui.postDelayed(this, 500) } }

    @SuppressLint("SetTextI18n")
    private fun refresh() {
        val l = Lab.link
        val warns = Health.warnings(this, Lab.enabled)
        warnBox.visibility = if (warns.isEmpty()) View.GONE else View.VISIBLE
        warnText.text = warns.joinToString("\n") { "! $it" }
        btButton.visibility = if (LinkKind.BLUETOOTH in Lab.enabled && Health.hasBluetooth(this) && !Health.bluetoothOn(this)) View.VISIBLE else View.GONE
        if (l == null) {
            stateText.text = "● STOPPED"; stateText.setTextColor(Hud.DIM)
            linksText.text = "-"; peersText.text = "-"
        } else {
            stateText.text = "● RUNNING AS ${l.role.name} · ROOM ${Integer.toHexString(l.room).uppercase()}"; stateText.setTextColor(Hud.OK)
            linksText.text = l.linkStates().entries.joinToString("\n") { (k, s) -> "${k.code.padEnd(2)}  $s" }
            val ps = l.peers()
            peersText.text = if (ps.isEmpty()) "nobody yet" else ps.joinToString("\n") { p ->
                "${p.name} (${p.role.lowercase()}) · using ${p.via?.let { "${it.code} ${it.title}" } ?: "NOTHING"} · alive on ${p.alive.joinToString(" ") { it.code }.ifEmpty { "-" }}" }
        }
        if (Lab.lastResult.isNotEmpty()) resultText.text = Lab.lastResult
        stateText.text = stateText.text.toString() + if (Lab.liveLine.isNotEmpty() && l != null) "\n" + Lab.liveLine.uppercase() else ""
        pageButton.text = if (Broadcast.stage == null) "START THE PAGE" else "STOP THE PAGE"
        pageText.text = Broadcast.status()
        eventsText.text = synchronized(Lab.events) { Lab.events.joinToString("\n") }
    }

    override fun onDestroy() { ui.removeCallbacks(refresher); super.onDestroy() }
}
