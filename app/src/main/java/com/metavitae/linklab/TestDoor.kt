package com.metavitae.linklab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kithe.link.LinkKind
import com.kithe.link.Role

/**
 * Lets CC run Link Lab from the computer, no hands:
 *   adb shell am broadcast -n com.metavitae.linklab/.TestDoor -a com.metavitae.linklab.DO --es cmd start --es role host --es links 1,2,3
 *   ... --es cmd race --es via auto|1|2|3|WD --ei hz 15 --ei secs 30 --ei size 300
 *   ... --es cmd anchor-off | anchor-on      (host: drop / bring back its own network, for fallback tests)
 *   ... --es cmd wd-off | wd-on | bt-off | bt-on   (host: drop / bring back Wi-Fi Direct or Bluetooth)
 *   ... --es cmd result [--ez cold true]   (guest = a fight anchor: hand the end result to the MC until it confirms)
 *   ... --es cmd page-on | page-off | page-status | votes-clear   (the one broadcast page, port 8088)
 *   ... --es cmd small | stop | status        (status is written to logs/status.txt and logcat tag LinkLab)
 */
class TestDoor : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Lab.init(c)
        val out = when (i.getStringExtra("cmd")) {
            "start" -> {
                i.getStringExtra("role")?.let { Lab.role = if (it.equals("guest", true)) Role.GUEST else Role.HOST }
                i.getStringExtra("links")?.let { s -> Lab.enabled = s.split(',').mapNotNull { LinkKind.byCode(it.trim()) }.toMutableSet() }
                Lab.start(c); "started"
            }
            "stop" -> { Lab.stop(); "stopped" }
            "mark" -> { Lab.mark(); "marked" }
            "anchor-off" -> { Lab.link?.setOwnNetwork(false); "own network off" }
            "anchor-on" -> { Lab.link?.setOwnNetwork(true); "own network on" }
            "wd-off" -> { Lab.link?.setDirect(false); "Wi-Fi Direct group off" }
            "wd-on" -> { Lab.link?.setDirect(true); "Wi-Fi Direct group on" }
            "bt-off" -> { Lab.link?.setBluetooth(false); "Bluetooth link off" }
            "bt-on" -> { Lab.link?.setBluetooth(true); "Bluetooth link on" }
            "race" -> Lab.race(i.getIntExtra("hz", 15), i.getIntExtra("secs", 30), i.getIntExtra("size", 300), via(i))
            "small" -> Lab.race(i.getIntExtra("hz", 1), i.getIntExtra("secs", 30), i.getIntExtra("size", 40), via(i))
            "result" -> Lab.result(c, i.getBooleanExtra("cold", false))
            "page-on" -> Broadcast.start(c)
            "page-off" -> Broadcast.stop()
            "page-status" -> Broadcast.status()
            "votes-clear" -> { Broadcast.stage?.clearVotes(); "votes cleared" }
            else -> ""
        }
        val st = Lab.status() + "\nrelay: " + Lab.relayLine + "\n" + Broadcast.status()
        Logbook.dir(c).resolve("status.txt").writeText("${Logbook.now()}\n$out\n$st")
        Lab.log(null, "test door: ${i.getStringExtra("cmd")} -> $out")
        android.util.Log.i("LinkLab", "STATUS\n$st")
    }
    private fun via(i: Intent) = i.getStringExtra("via")?.let { if (it.equals("auto", true)) null else LinkKind.byCode(it) }
}
