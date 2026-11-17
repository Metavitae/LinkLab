package com.metavitae.linklab

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.kithe.link.KitheLink
import com.kithe.link.LinkKind
import com.kithe.link.Role
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The tests, on top of Kithe Link. One instance per app, so the screen and the test door share it.
 * RACE: the host sends race-sized updates (300 bytes) N times a second; each guest answers every one;
 * both sides count what arrived, the gaps and the round trip, and on which link it travelled.
 */
object Lab {
    private lateinit var app: Context
    var link: KitheLink? = null; private set
    var role = Role.HOST
    var enabled = mutableSetOf(LinkKind.ANCHOR, LinkKind.VENUE_WIFI, LinkKind.BLUETOOTH)
    val events = ArrayDeque<String>()
    @Volatile var lastResult = ""
    /** Guest, during a race: a big live line for someone walking with the phone. */
    @Volatile var liveLine = ""
    @Volatile var running: Run? = null; private set
    private val exec = Executors.newSingleThreadScheduledExecutor { Thread(it, "lab-race").apply { isDaemon = true } }
    private val name get() = Build.MODEL

    fun init(c: Context) { if (!::app.isInitialized) app = c.applicationContext }

    fun log(kind: LinkKind?, text: String) {
        val line = "${Logbook.now().substring(11, 19)}  ${kind?.code?.let { "[$it] " } ?: ""}$text"
        synchronized(events) { events.addFirst(line); while (events.size > 14) events.removeLast() }
        Log.i("LinkLab", line)
        if (::app.isInitialized) Logbook.append(app, "events", "time,phone,role,link,event", listOf(Logbook.now(), name, role, kind?.code, text))
    }

    fun start(c: Context) {
        init(c)
        stop()
        val l = KitheLink(app, role, name, enabled.toSet(), listener = object : KitheLink.Listener {
            override fun onMessage(from: Long, via: LinkKind, payload: ByteArray) = message(from, via, payload)
            override fun onPeerVia(peer: Long, name: String, old: LinkKind?, new: LinkKind?) =
                log(new ?: old, when { old == null -> "$name found, using ${new!!.title}"; new == null -> "$name LOST on every link"
                    else -> "$name moved ${old.code} -> ${new.code} (${if (LinkKind.DEFAULT_ORDER.indexOf(new) > LinkKind.DEFAULT_ORDER.indexOf(old)) "fell back" else "climbed back"})" })
            override fun onEvent(kind: LinkKind?, text: String) = log(kind, text)
        })
        link = l
        l.start()
    }

    /** Walk helper: the person taps MARK when the signal stops (or at a spot); the log gets the exact moment. */
    @Volatile var marks = 0
    fun mark() {
        marks++
        val alive = link?.peers()?.joinToString(" | ") { p -> "${p.name} alive ${p.alive.joinToString(" ") { it.code }.ifEmpty { "none" }}" } ?: "not running"
        log(null, "MARK $marks · $alive · $liveLine")
        if (::app.isInitialized) Logbook.text(app, "results.txt", "${Logbook.now()}  ${Build.MODEL}  MARK $marks · $alive · $liveLine")
    }


    // ---------------- relay (Nightlife cells): a fight's anchor hands its END RESULT to the MC ----------------
    @Volatile var relayLine = ""
    @Volatile private var relayId = 0
    @Volatile private var relayAck = false
    @Volatile private var relayVia = ""

    /**
     * Guest (the fight's anchor phone): the fight ended; send its result to the MC phone until the MC confirms.
     * cold = this phone was NOT linked to the MC during the fight: start the link now, like a real cell would.
     * Logs: seconds until the MC was found, until the MC confirmed, on which link, how many sends.
     */
    fun result(c: Context, cold: Boolean): String {
        init(c)
        if (role != Role.GUEST) return "Send results from the GUEST phone (the fight's anchor)."
        val id = (SystemClock.elapsedRealtime() and 0x7FFFFFFF).toInt()
        relayId = id; relayAck = false; relayVia = ""
        val t0 = SystemClock.elapsedRealtime()
        if (cold || link == null) start(c)
        val text = "fight end · anchor ${Build.MODEL} · winner ${Build.MODEL} · places 1-3 · time 02:41.3 · " + "x".repeat(120)
        val bytes = text.toByteArray()
        relayLine = "result: looking for the MC phone..."
        log(null, "RELAY ${if (cold) "COLD" else "WARM"}: fight ended, sending the result to the MC")
        Thread {
            var found = -1L; var sends = 0
            while (!relayAck && SystemClock.elapsedRealtime() - t0 < 120_000) {
                val host = link?.peers()?.firstOrNull { it.role.equals("HOST", true) && it.via != null }
                if (host != null) {
                    if (found < 0) { found = SystemClock.elapsedRealtime() - t0; relayLine = String.format(Locale.US, "result: MC found after %.1f s via %s, sending...", found / 1000.0, host.via!!.code) }
                    val b = ByteBuffer.allocate(9 + bytes.size).put('X'.code.toByte()).putInt(id).putInt(bytes.size).put(bytes).array()
                    link?.send(b, to = host.id); sends++
                }
                Thread.sleep(400)
            }
            val total = SystemClock.elapsedRealtime() - t0
            val kind = if (cold) "COLD" else "WARM"
            val out = if (relayAck) String.format(Locale.US, "RELAY %s · MC found %.1f s · MC confirmed %.1f s · via %s · sends %d", kind, found / 1000.0, total / 1000.0, relayVia, sends)
                      else String.format(Locale.US, "RELAY %s · NOT confirmed in 120 s · MC found %s · sends %d", kind, if (found < 0) "never" else String.format(Locale.US, "%.1f s", found / 1000.0), sends)
            relayLine = out; lastResult = out; log(null, out)
            Logbook.text(app, "results.txt", "${Logbook.now()}  ${Build.MODEL}  $out")
            Logbook.append(app, "relay", "time,phone,kind,found_s,confirmed_s,via,sends,links", listOf(Logbook.now(), Build.MODEL, kind.lowercase(),
                if (found < 0) "" else found / 1000.0, if (relayAck) total / 1000.0 else "", relayVia, sends, enabled.joinToString(" ") { it.code }))
        }.apply { isDaemon = true; start() }
        return "relay ${if (cold) "cold" else "warm"} started"
    }

    fun stop() { running?.future?.cancel(false); running = null; link?.stop(); link = null }

    // ---------------- race ----------------
    class Run(val id: Int, val hz: Int, val secs: Int, val size: Int, val via: LinkKind?) {
        var sent = 0; var notSent = 0
        val rtts = ArrayList<Double>()
        val viaEcho = sortedMapOf<String, Int>()
        val guestReports = ArrayList<String>()
        var future: ScheduledFuture<*>? = null
        val t0 = SystemClock.elapsedRealtime()
    }
    class In(val id: Int) {
        val seen = HashSet<Int>(); var min = Int.MAX_VALUE; var max = 0; var last = 0L; var maxGap = 0L
        val gaps = ArrayList<Long>(); val via = sortedMapOf<String, Int>(); var total = -1; var done = false
        var win = 0; var winStart = 0L; var winVia = ""
    }
    private val ins = HashMap<Int, In>()
    private val gotResults = HashSet<Int>()

    /** Host only. [via] null = automatic (best alive link). */
    fun race(hz: Int, secs: Int, size: Int, via: LinkKind?): String {
        val l = link ?: return "Start first."
        if (role != Role.HOST) return "Run the test on the HOST phone."
        if (running != null) return "A test is already running."
        val r = Run((SystemClock.elapsedRealtime() and 0x7FFFFFFF).toInt(), hz, secs, size, via)
        running = r
        lastResult = "Running: ${hz} a second for ${secs} s on ${via?.title ?: "AUTO"}..."
        log(via, lastResult)
        val total = hz * secs
        var seq = 0
        r.future = exec.scheduleAtFixedRate({
            seq++
            if (seq > total) {
                r.future?.cancel(false)
                val fin = ByteBuffer.allocate(9).put('F'.code.toByte()).putInt(r.id).putInt(r.sent).array()
                repeat(3) { l.send(fin, force = via) }
                exec.schedule({ finishHost(r) }, 2500, TimeUnit.MILLISECONDS)
                return@scheduleAtFixedRate
            }
            val b = ByteBuffer.allocate(maxOf(size, 19)).put('R'.code.toByte()).putInt(r.id).putInt(seq).putLong(System.nanoTime()).putShort(hz.toShort()).array()
            if (l.send(b, force = via) > 0) r.sent++ else r.notSent++
        }, 0, 1_000_000_000L / hz, TimeUnit.NANOSECONDS)
        return lastResult
    }

    private fun message(from: Long, via: LinkKind, p: ByteArray) {
        if (p.isEmpty()) return
        val bb = ByteBuffer.wrap(p)
        when (p[0].toInt().toChar()) {
            'R' -> {                                  // guest: count it and answer on the same link
                bb.get(); val id = bb.int; val seq = bb.int
                val now = SystemClock.elapsedRealtime()
                val st = synchronized(ins) { ins.getOrPut(id) { In(id).also { log(via, "race update arriving from the host") } } }
                if (st.seen.add(seq)) {
                    st.min = minOf(st.min, seq); st.max = maxOf(st.max, seq)
                    if (st.last > 0) { val g = now - st.last; st.gaps += g; st.maxGap = maxOf(st.maxGap, g) }
                    st.last = now; st.via.merge(via.code, 1) { a, b -> a + b }
                    st.win++; st.winVia = via.code
                    if (st.winStart == 0L) st.winStart = now
                    if (now - st.winStart >= 5000) {      // every 5 s: what arrived, on which link (for walks and distance)
                        val rate = st.win * 1000.0 / (now - st.winStart)
                        liveLine = String.format(Locale.US, "receiving %.1f a second via %s", rate, st.winVia)
                        val alive = link?.peers()?.firstOrNull { it.id == from }?.alive?.joinToString(" ") { it.code } ?: ""
                        Logbook.append(app, "race-live", "time,phone,run,per_second,via,max_gap_ms_so_far,alive_links",
                            listOf(Logbook.now(), Build.MODEL, id, String.format(Locale.US, "%.1f", rate), st.winVia, st.maxGap, alive))
                        st.win = 0; st.winStart = now
                    }
                }
                val echo = p.copyOfRange(0, 17).also { it[0] = 'E'.code.toByte() }
                link?.send(echo, to = from, force = via)
            }
            'E' -> {                                  // host: round trip
                bb.get(); val id = bb.int; bb.int; val t = bb.long
                val r = running ?: return
                if (id != r.id) return
                synchronized(r) { r.rtts += (System.nanoTime() - t) / 1e6; r.viaEcho.merge(via.code, 1) { a, b -> a + b } }
            }
            'F' -> {                                  // guest: the host finished; report back
                bb.get(); val id = bb.int; val total = bb.int
                val st = synchronized(ins) { ins[id] } ?: return
                if (st.done) return
                st.done = true; st.total = total
                val text = guestSummary(st)
                lastResult = "GUEST · $text"; log(via, lastResult)
                Logbook.text(app, "results.txt", "${Logbook.now()}  ${Build.MODEL}  GUEST  $text")
                link?.send(("S" + Build.MODEL + ": " + text).toByteArray(), to = from)
            }
            'X' -> {                                  // MC: a fight's result arrived; confirm every time (the anchor stops on the first)
                bb.get(); val id = bb.int; val n = bb.int; val txt = String(p, 9, minOf(n, p.size - 9))
                val first = synchronized(gotResults) { gotResults.add(id) }
                if (first) { val who = link?.peers()?.firstOrNull { it.id == from }?.name ?: "?"
                    lastResult = "MC · result from $who via ${via.code}: ${txt.take(60)}"; log(via, lastResult)
                    Logbook.text(app, "results.txt", "${Logbook.now()}  ${Build.MODEL}  $lastResult") }
                link?.send(ByteBuffer.allocate(5).put('Y'.code.toByte()).putInt(id).array(), to = from)
            }
            'Y' -> { bb.get(); if (bb.int == relayId && !relayAck) { relayVia = via.code; relayAck = true } }
            'S' -> { val r = running; val s = String(p, 1, p.size - 1); r?.guestReports?.add(s) ?: run { lastResult += "\n$s" }; log(via, "guest report: $s") }
        }
    }

    private fun guestSummary(st: In): String {
        val got = st.seen.size
        val exp = if (st.total > 0) st.total else (st.max - st.min + 1)
        val lost = if (exp > 0) 100.0 * (exp - got) / exp else 0.0
        val g = st.gaps.sorted()
        fun pc(q: Double) = if (g.isEmpty()) 0 else g[minOf(g.size - 1, (g.size * q).toInt())]
        return String.format(Locale.US, "got %d of %d (lost %.1f%%) · gap median %d ms, p95 %d, max %d, over 200 ms %d, over 500 ms %d · via %s",
            got, exp, lost, pc(0.5), pc(0.95), st.maxGap, g.count { it > 200 }, g.count { it > 500 }, st.via)
    }

    private fun finishHost(r: Run) {
        val rt = synchronized(r) { r.rtts.sorted() }
        fun pc(q: Double) = if (rt.isEmpty()) 0.0 else rt[minOf(rt.size - 1, (rt.size * q).toInt())]
        val peers = link?.peers()?.size ?: 0
        val text = String.format(Locale.US, "HOST · %s · %d a second · %d s · sent %d (not sent, link down: %d) · answers %d (%.1f%%) · round trip median %.0f ms, p95 %.0f, max %.0f · via %s · guests %d",
            r.via?.title ?: "AUTO", r.hz, r.secs, r.sent, r.notSent, rt.size, if (r.sent > 0) 100.0 * rt.size / (r.sent * maxOf(peers, 1)) else 0.0,
            pc(0.5), pc(0.95), rt.lastOrNull() ?: 0.0, r.viaEcho, peers)
        exec.schedule({
            val all = (listOf(text) + r.guestReports.map { "GUEST $it" }).joinToString("\n")
            lastResult = all
            log(r.via, text)
            Logbook.text(app, "results.txt", "${Logbook.now()}  ${Build.MODEL}  $all")
            Logbook.append(app, "race", "time,phone,via,hz,secs,size,sent,not_sent,answers,rtt_median,rtt_p95,rtt_max,via_counts,guest_reports",
                listOf(Logbook.now(), Build.MODEL, r.via?.code ?: "AUTO", r.hz, r.secs, r.size, r.sent, r.notSent, rt.size, pc(0.5), pc(0.95), rt.lastOrNull() ?: 0.0, r.viaEcho.toString(), r.guestReports.joinToString(" | ")))
            running = null
        }, 1500, TimeUnit.MILLISECONDS)
    }

    /** Plain-words status for the test door (adb) and the screen. */
    fun status(): String {
        val l = link ?: return "stopped · role ${role.name} · links ${enabled.joinToString(" ") { it.code }}"
        return buildString {
            append("running as ${role.name} · room ${Integer.toHexString(l.room)}\n")
            l.warnings().forEach { append("WARNING $it\n") }
            l.linkStates().forEach { (k, s) -> append("${k.code} ${k.title}: $s\n") }
            l.peers().forEach { p -> append("peer ${p.name} (${p.role}) via ${p.via?.code ?: "-"} alive ${p.alive.joinToString(" ") { it.code }}\n") }
            if (lastResult.isNotEmpty()) append("last result: $lastResult\n")
        }
    }
}
