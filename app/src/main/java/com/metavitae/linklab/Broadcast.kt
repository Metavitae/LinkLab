package com.metavitae.linklab

import android.content.Context
import android.net.wifi.WifiManager
import com.metavitae.linklab.stage.FakeFeeds
import com.metavitae.linklab.stage.SsgpFeed
import com.metavitae.linklab.stage.Stage
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The one broadcast page, on this (MC) phone: two fake games, SSGP live on the Wi-Fi (read-only), and one saved SSGP race.
 * Test tool for Nightlife; the page code itself lives in stage/ (plain Java, also runs on the laptop).
 */
object Broadcast {
    @Volatile var stage: Stage? = null; private set
    private var lock: WifiManager.MulticastLock? = null

    fun start(c: Context): String {
        stage?.let { return "already on · ${urls().joinToString(" · ")}" }
        val app = c.applicationContext
        val st = try { Stage { name -> try { app.assets.open(name).use { it.readBytes() } } catch (e: Exception) { null } } }
                 catch (e: Exception) { return "could not open port ${Stage.PORT}: ${e.message}" }
        // SSGP's race arrives as Wi-Fi broadcasts: Android drops those unless an app holds this lock
        lock = try { (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("linklab-stage").apply { setReferenceCounted(false); acquire() } } catch (e: Exception) { null }
        st.add(FakeFeeds.Marbles()); st.add(FakeFeeds.Arena()); st.add(SsgpFeed.live())
        try { st.add(SsgpFeed.saved(app.assets.open("ssgp-saved-race.ssr").use { it.readBytes() }, "saved race")) } catch (e: Exception) { }
        stage = st
        val u = urls()
        Lab.log(null, "broadcast page on: ${u.joinToString(" · ").ifEmpty { "no network address yet" }}")
        return "page on · ${u.joinToString(" · ")}"
    }

    fun stop(): String {
        stage?.stop(); stage = null
        try { lock?.release() } catch (e: Exception) { }; lock = null
        return "page off"
    }

    /** Every address a browser could use: Wi-Fi, own hotspot, Wi-Fi Direct group. */
    fun urls(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { "http://${it.hostAddress}:${Stage.PORT}  (${ni.name})" } }
    } catch (e: Exception) { emptyList() }

    fun status(): String = stage?.let { "page ON · ${it.summary()} · served ${it.served}\n" + urls().joinToString("\n") + "\n" +
        it.feeds().joinToString("\n") { f -> "${f.id()}: ${if (f.alive()) "live" else "silent"} · ${f.version()}" } } ?: "page off"
}
