package com.metavitae.linklab.stage;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * THE ONE BROADCAST PAGE (Nightlife, founder Nov 17): the MC phone serves one web page for every game.
 * Spectators on any phone (iPhones too) or a laptop open http://<MC phone>:8088 on the same Wi-Fi.
 *   /          the page (drawn in the browser from small data, never from screens or video)
 *   /feeds     every competition's newest frame + the vote counts (the page asks ~10 times a second)
 *   /stage?id= one competition's track or arena, once
 *   POST /vote one vote per phone, counted HERE only; it never reaches a game
 * Safety rules: data flows games -> page only; nothing here can command a game; no codes, no kill switch, no secrets.
 */
public final class Stage {
    public static final int PORT = 8088;

    private final Function<String, byte[]> asset;
    private final List<Feed> feeds = new CopyOnWriteArrayList<>();
    private final ServerSocket server;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private volatile boolean running;

    // votes: one per phone. A phone = its own random id (kept in the browser) AND its network address.
    private final Map<String, Integer> votes = new HashMap<>();
    private final Set<String> votedIds = new HashSet<>(), votedAddrs = new HashSet<>();
    private final Map<String, Long> seenAddrs = new HashMap<>();
    /** Count of requests served, for the tests. */
    public volatile long served;

    public Stage(Function<String, byte[]> asset) throws java.io.IOException {
        this.asset = asset;
        server = new ServerSocket(PORT);
        running = true;
        Thread t = new Thread(() -> {
            while (running) { try { Socket s = server.accept(); pool.execute(() -> handle(s)); } catch (Exception e) { } }
        }, "stage-accept");
        t.setDaemon(true); t.start();
    }

    public void add(Feed f) { feeds.add(f); }
    public List<Feed> feeds() { return feeds; }
    public void stop() {
        running = false;
        try { server.close(); } catch (Exception e) { }
        pool.shutdownNow();
        for (Feed f : feeds) f.stop();
        feeds.clear();
    }

    /** Guests (browsers) seen in the last 5 s, and all votes, for the MC screen. */
    public synchronized String summary() {
        long now = System.currentTimeMillis(); int g = 0;
        for (long t : seenAddrs.values()) if (now - t < 5000) g++;
        StringBuilder b = new StringBuilder(g + " watching now · votes ");
        if (votes.isEmpty()) b.append("none");
        for (Map.Entry<String, Integer> e : votes.entrySet()) b.append(e.getKey()).append(' ').append(e.getValue()).append("  ");
        return b.toString().trim();
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(4000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String first = r.readLine(); if (first == null) return;
            String[] parts = first.split(" ");
            String method = parts[0], full = parts.length > 1 ? parts[1] : "/";
            String path = full.contains("?") ? full.substring(0, full.indexOf('?')) : full;
            Map<String, String> q = query(full.contains("?") ? full.substring(full.indexOf('?') + 1) : "");
            int len = 0; String line;
            while ((line = r.readLine()) != null && !line.isEmpty()) if (line.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(line.substring(15).trim());
            if (len > 0 && len < 512) { char[] cb = new char[len]; int got = 0; while (got < len) { int k = r.read(cb, got, len - got); if (k < 0) break; got += k; } q.putAll(query(new String(cb, 0, got))); }
            String addr = s.getInetAddress().getHostAddress();
            synchronized (this) { seenAddrs.put(addr, System.currentTimeMillis()); }
            served++;
            String type = "application/json"; byte[] body;
            switch (path) {
                case "/": case "/index.html": type = "text/html; charset=utf-8"; body = asset.apply("stage.html"); break;
                case "/feeds": body = feedsJson().getBytes(StandardCharsets.UTF_8); break;
                case "/stage": { Feed f = find(q.get("id")); String j = f == null ? null : f.stageJson(); body = (j == null ? "null" : j).getBytes(StandardCharsets.UTF_8); break; }
                case "/vote": body = ("POST".equals(method) ? vote(q.get("c"), q.get("v"), addr) : "{\"ok\":false,\"why\":\"post only\"}").getBytes(StandardCharsets.UTF_8); break;
                default: type = "text/plain"; body = "not here".getBytes(StandardCharsets.UTF_8);
            }
            if (body == null) body = "missing".getBytes(StandardCharsets.UTF_8);
            OutputStream out = s.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(body); out.flush();
        } catch (Exception e) {
        } finally { try { s.close(); } catch (Exception e) { } }
    }

    private Feed find(String id) { if (id != null) for (Feed f : feeds) if (f.id().equals(id)) return f; return null; }

    private String feedsJson() {
        StringBuilder b = new StringBuilder("{\"now\":").append(System.currentTimeMillis()).append(",\"feeds\":[");
        boolean first = true;
        for (Feed f : feeds) {
            String fr = f.frameJson();
            if (!first) b.append(','); first = false;
            b.append("{\"id\":").append(J.s(f.id())).append(",\"title\":").append(J.s(f.title())).append(",\"ver\":").append(J.s(f.version()))
             .append(",\"alive\":").append(f.alive()).append(",\"frame\":").append(fr == null ? "null" : fr).append('}');
        }
        b.append("],\"votes\":{");
        synchronized (this) {
            first = true;
            for (Map.Entry<String, Integer> e : votes.entrySet()) { if (!first) b.append(','); first = false; b.append(J.s(e.getKey())).append(':').append(e.getValue()); }
        }
        return b.append("}}").toString();
    }

    private synchronized String vote(String comp, String voter, String addr) {
        if (comp == null || find(comp) == null) return "{\"ok\":false,\"why\":\"no such competition\"}";
        if (voter == null || voter.length() < 8 || voter.length() > 64) return "{\"ok\":false,\"why\":\"no phone id\"}";
        if (votedIds.contains(voter) || votedAddrs.contains(addr)) return "{\"ok\":false,\"why\":\"this phone already voted\"}";
        votedIds.add(voter); votedAddrs.add(addr);
        votes.merge(comp, 1, Integer::sum);
        return "{\"ok\":true}";
    }

    /** For the tests: forget every vote (MC only, from the phone, never from the page). */
    public synchronized void clearVotes() { votes.clear(); votedIds.clear(); votedAddrs.clear(); }

    private static Map<String, String> query(String q) {
        Map<String, String> m = new HashMap<>();
        for (String kv : q.split("&")) {
            int i = kv.indexOf('='); if (i <= 0) continue;
            try { m.put(java.net.URLDecoder.decode(kv.substring(0, i), "UTF-8"), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8")); } catch (Exception e) { }
        }
        return m;
    }

}
