package com.metavitae.linklab.stage;

import com.metavitae.linklab.stage.ssgp.Track;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * SIX SUNS GP, READ-ONLY: listens to the race SSGP already shares on the Wi-Fi (UDP 47611, 15 a second, Link.encode)
 * or plays one of SSGP's own saved races (.ssr), and turns it into the page's frames. Nothing is ever sent to SSGP.
 * The track is rebuilt here from the race's number with a copy of SSGP's own track maker (stage/ssgp/Track.java).
 * SSGP sends no events, so they are worked out here by comparing one moment with the next.
 */
public final class SsgpFeed implements Feed {
    public static final int PORT = 47611;
    private static final int MAGIC = 0x53534750;
    private static final String[] RIVAL_NAMES = {"RIVAL 1", "RIVAL 2", "RIVAL 3", "RIVAL 4", "RIVAL 5", "RIVAL 6", "RIVAL 7"};
    private static final int[] COLORS = {0xFFB020, 0x5CE1E6, 0xFF4D5E, 0x5BF0A0, 0xB28CFF, 0xF2F2F2, 0xFF8AD8, 0x8AB4FF};

    private final String id; private final String label;
    private volatile boolean running = true;
    private volatile long lastAt;
    private volatile String frame, stage;
    private volatile long seed = Long.MIN_VALUE; private volatile float sizeM;
    private volatile Track track;
    private volatile int packetVer = -1; private volatile String host = "";
    private final EventLog ev = new EventLog();
    private int[] lastOrder = new int[0]; private int[] lastLaps = new int[0]; private boolean[] lastOut = new boolean[0], lastFin = new boolean[0], lastShield = new boolean[0];
    private int lastBlasts; private float lastT = -1;
    /** For the report: how many packets came in and how many could be read. */
    public volatile int packets, readOk;

    /** Live: listen on the Wi-Fi. */
    public static SsgpFeed live() { SsgpFeed f = new SsgpFeed("ssgp-live", "SIX SUNS GP · live on this Wi-Fi"); f.startListening(); return f; }
    /** Saved race: plays SSGP's own .ssr file in real time, then again (like SSGP's WATCH A SAVED RACE). */
    public static SsgpFeed saved(byte[] ssr, String name) { SsgpFeed f = new SsgpFeed("ssgp-saved", "SIX SUNS GP · " + name); f.startReplay(ssr); return f; }

    private SsgpFeed(String id, String label) { this.id = id; this.label = label; }

    public String id() { return id; }
    public String title() { return label + (host.isEmpty() ? "" : " · " + host); }
    /** SSGP's packets carry only their format number (2), not the game's version: see the report. */
    public String version() { return packetVer < 0 ? "?" : "ssgp-packet-" + packetVer; }
    public String stageJson() { return stage; }
    public String frameJson() { return frame; }
    public boolean alive() { return System.currentTimeMillis() - lastAt < 3000; }
    public void stop() { running = false; DatagramSocket s = sock; if (s != null) s.close(); }

    private volatile DatagramSocket sock;
    private void startListening() {
        Thread t = new Thread(() -> {
            try {
                DatagramSocket s = new DatagramSocket(null); s.setReuseAddress(true); s.setBroadcast(true); s.setSoTimeout(500); s.bind(new InetSocketAddress(PORT)); sock = s;
                byte[] buf = new byte[4096];
                while (running) {
                    try { DatagramPacket p = new DatagramPacket(buf, buf.length); s.receive(p); take(Arrays.copyOf(p.getData(), p.getLength())); } catch (java.net.SocketTimeoutException e) { }
                }
            } catch (Exception e) { }
        }, "ssgp-listen");
        t.setDaemon(true); t.start();
    }

    private void startReplay(byte[] ssr) {
        Thread t = new Thread(() -> {
            List<int[]> times = new ArrayList<>(); List<byte[]> msgs = new ArrayList<>();
            try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(ssr))) {
                while (true) { int tm = in.readInt(); byte[] b = new byte[in.readUnsignedShort()]; in.readFully(b); times.add(new int[]{tm}); msgs.add(b); }
            } catch (Exception e) { }
            try {
                while (running && !msgs.isEmpty()) {
                    long start = System.currentTimeMillis();
                    resetEvents();
                    for (int i = 0; i < msgs.size() && running; i++) {
                        long wait = start + times.get(i)[0] - System.currentTimeMillis(); if (wait > 0) Thread.sleep(wait);
                        take(msgs.get(i));
                    }
                    for (int k = 0; k < 60 && running; k++) { Thread.sleep(100); lastAt = System.currentTimeMillis(); }
                }
            } catch (InterruptedException e) { }
        }, "ssgp-replay");
        t.setDaemon(true); t.start();
    }

    private synchronized void resetEvents() { ev.clear(); lastOrder = new int[0]; lastT = -1; }

    /** TrackChoice.sizeX / floorGap, copied from SSGP (read-only source). */
    static float sizeX(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L; z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL; z = z ^ (z >>> 31);
        return 1.4f + ((float) (z >>> 40) / (float) (1L << 24)) * 1.1f;
    }
    static float floorGap(long seed, float sizeM) { float widthM = sizeM / sizeX(seed); return Math.max(0.06f, Math.min(0.11f, 0.55f / widthM)); }

    private void buildTrack(long sd, float sz) {
        Track t = Track.generate(sd, sizeX(sd), floorGap(sd, sz));
        float L = t.length(); int n = Math.max(200, Math.min(1500, (int) (L / 0.02f)));
        StringBuilder a = new StringBuilder(), b = new StringBuilder(), c = new StringBuilder(), fl = new StringBuilder();
        for (int i = 0; i <= n; i++) {
            float s0 = L * i / n; float[] p = t.pose(s0, -Track.HALF_W), q = t.pose(s0, Track.HALF_W), m = t.pose(s0, 0);
            String sep = i > 0 ? "," : "";
            a.append(sep).append(J.f(p[0])).append(',').append(J.f(p[2]));
            b.append(sep).append(J.f(q[0])).append(',').append(J.f(q[2]));
            c.append(sep).append(J.f(m[0])).append(',').append(J.f(m[2]));
            fl.append(sep).append(t.drawFloorAt(s0));
        }
        stage = "{\"kind\":\"race\",\"edges\":[[" + a + "],[" + b + "]],\"lines\":[[" + c + "]],\"floor\":[" + fl + "],\"floors\":" + t.floors() + ",\"width\":" + J.f(2 * Track.HALF_W) + ",\"seed\":" + sd + "}";
        track = t;
    }

    /** One SSGP message (Link.encode, packet format 2). */
    private synchronized void take(byte[] p) {
        packets++;
        try {
            ByteBuffer b = ByteBuffer.wrap(p);
            if (b.getInt() != MAGIC) return;
            int ver = b.get();
            long sd = b.getLong(); float sz = b.getFloat(); b.get(); b.get(); int laps = b.get(); int n = b.get();
            byte[] hn = new byte[b.get()]; b.get(hn); int flags = b.get();
            if (sd != seed || sz != sizeM || track == null) { seed = sd; sizeM = sz; track = null; stage = null; buildTrack(sd, sz); ev.clear(); lastOrder = new int[0]; }
            packetVer = ver; host = new String(hn);
            float time = b.getFloat();
            int m = n + 1;  // ship 0 = the racing phone's own pilot, 1..n = rivals
            float[] s = new float[m], off = new float[m], drop = new float[m], fin = new float[m]; int[] lap = new int[m]; boolean[] out = new boolean[m];
            for (int i = 0; i < m; i++) { s[i] = b.getFloat(); off[i] = b.getFloat(); b.getFloat(); drop[i] = b.getFloat(); b.getFloat(); b.get(); lap[i] = b.get(); out[i] = b.get() != 0; fin[i] = b.getFloat(); b.get(); b.get(); }
            int nt = b.get() & 0xff; float[][] things = new float[nt][];
            for (int i = 0; i < nt; i++) { int kind = b.get(); b.get(); float ts = b.getFloat(), to = b.getFloat(); b.get(); things[i] = new float[]{ts, to, kind}; }
            int np = b.get() & 0xff; b.position(b.position() + (np + 7) / 8);
            int nb = b.get() & 0xff; float[][] blasts = new float[nb][]; for (int i = 0; i < nb; i++) blasts[i] = new float[]{b.getFloat(), b.getFloat(), b.getFloat()};
            String[] names = new String[m]; names[0] = "PILOT · " + host;
            for (int i = 0; i < n; i++) { int sid = b.getInt(); byte[] nm = new byte[b.get()]; b.get(nm); names[i + 1] = sid != 0 && nm.length > 0 ? new String(nm) + " ★" : RIVAL_NAMES[i % RIVAL_NAMES.length]; }
            boolean[] shield = new boolean[m]; if (b.remaining() >= m) for (int i = 0; i < m; i++) shield[i] = b.get() != 0;
            readOk++;
            lastAt = System.currentTimeMillis();
            frame(time, laps, m, s, off, drop, fin, lap, out, things, blasts, names, shield, (flags & 2) != 0);
        } catch (Exception e) { }
    }

    private void frame(float time, int laps, int m, float[] s, float[] off, float[] drop, float[] fin, int[] lap, boolean[] out, float[][] things, float[][] blasts, String[] names, boolean[] shield, boolean started) {
        Track t = track; if (t == null) return;
        float L = t.length();
        Integer[] ord = new Integer[m]; for (int i = 0; i < m; i++) ord[i] = i;
        Arrays.sort(ord, (a, c) -> {
            if (out[a] != out[c]) return out[a] ? 1 : -1;
            if (fin[a] >= 0 && fin[c] >= 0) return Float.compare(fin[a], fin[c]);
            if (fin[a] >= 0) return -1; if (fin[c] >= 0) return 1;
            return Float.compare(lap[c] * L + s[c], lap[a] * L + s[a]);
        });
        // events, worked out by comparing with the moment before
        if (lastT >= 0 && time < lastT - 1) { ev.clear(); lastOrder = new int[0]; }
        if (lastOrder.length == m && started && time > 2) {
            if (ord[0] != lastOrder[0]) ev.add(time, "lead", ord[0], names[ord[0]] + " takes the lead");
            else for (int p = 1; p < m; p++) if (ord[p] != lastOrder[p] && !out[ord[p]] && fin[ord[p]] < 0) { ev.add(time, "pass", ord[p], names[ord[p]] + " up to P" + (p + 1)); break; }
            for (int i = 0; i < m; i++) {
                if (lap[i] > lastLaps[i] && fin[i] < 0) ev.add(time, "lap", i, names[i] + " · lap " + (lap[i] + 1) + " of " + laps);
                if (out[i] && !lastOut[i]) ev.add(time, "out", i, names[i] + " is OUT");
                if (fin[i] >= 0 && !lastFin[i]) ev.add(time, "finish", i, names[i] + " finishes P" + (1 + indexOf(ord, i)));
                if (shield[i] && !lastShield[i]) ev.add(time, "shield", i, names[i] + " · shield up");
            }
            if (blasts.length > lastBlasts) { int near = nearest(t, s, off, blasts[blasts.length - 1]); ev.add(time, "hit", near, "Blast near " + names[near]); }
        } else if (lastOrder.length != m && started) ev.add(time, "start", ord[0], "Race on · " + laps + " laps · " + m + " ships");
        lastOrder = new int[m]; for (int p = 0; p < m; p++) lastOrder[p] = ord[p];
        lastLaps = lap.clone(); lastOut = out.clone(); lastFin = new boolean[m]; for (int i = 0; i < m; i++) lastFin[i] = fin[i] >= 0; lastShield = shield.clone(); lastBlasts = blasts.length; lastT = time;

        StringBuilder b = new StringBuilder("{\"kind\":\"race\",\"ver\":").append(J.s(version())).append(",\"t\":").append(J.f2(time)).append(",\"laps\":").append(laps).append(",\"started\":").append(started).append(",\"seed\":").append(seed).append(",\"ents\":[");
        for (int p = 0; p < m; p++) {
            int i = ord[p]; float[] q = t.pose(s[i], off[i]);
            if (p > 0) b.append(',');
            b.append("{\"i\":").append(i).append(",\"n\":").append(J.s(names[i])).append(",\"c\":").append(J.hex(COLORS[i % COLORS.length]))
             .append(",\"x\":").append(J.f(q[0])).append(",\"y\":").append(J.f(q[2])).append(",\"h\":").append(J.f(q[3])).append(",\"fl\":").append(t.drawFloorAt(s[i]))
             .append(",\"p\":").append(p + 1).append(",\"lap\":").append(Math.min(laps, lap[i] + 1)).append(",\"out\":").append(out[i]).append(",\"fin\":").append(fin[i] >= 0).append(",\"sh\":").append(shield[i]).append('}');
        }
        b.append("],\"fx\":[");
        for (int i = 0; i < things.length; i++) { float[] q = t.pose(things[i][0], things[i][1]); if (i > 0) b.append(','); b.append('[').append(J.f(q[0])).append(',').append(J.f(q[2])).append(',').append((int) things[i][2]).append(']'); }
        frame = b.append("],\"ev\":").append(ev.json()).append('}').toString();
    }

    private static int indexOf(Integer[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return -1; }
    /** Blasts are [s, off, age]: the ship closest along the track. */
    private static int nearest(Track t, float[] s, float[] off, float[] bl) {
        int best = 0; float bd = Float.MAX_VALUE; float L = t.length();
        for (int i = 0; i < s.length; i++) { float d = Math.abs(((s[i] - bl[0]) % L + L * 1.5f) % L - L / 2); if (d < bd) { bd = d; best = i; } }
        return best;
    }
}
