package com.metavitae.linklab.stage;

import java.util.Random;

/** Two FAKE games for the one-page proof: a marble race on a curvy loop, and an arena where players tag each other. */
public final class FakeFeeds {
    private FakeFeeds() {}

    private abstract static class Ticking implements Feed {
        private final Thread th; volatile boolean running = true; volatile String frame;
        final long t0 = System.currentTimeMillis();
        Ticking(String name) {
            th = new Thread(() -> { while (running) { try { tick(); Thread.sleep(66); } catch (InterruptedException e) { return; } catch (Exception e) { } } }, name);
            th.setDaemon(true); th.start();
        }
        abstract void tick();
        double t() { return (System.currentTimeMillis() - t0) / 1000.0; }
        public String frameJson() { return frame; }
        public boolean alive() { return running; }
        public void stop() { running = false; th.interrupt(); }
    }

    static final int[] COLORS = {0xFFB020, 0x5CE1E6, 0xFF4D5E, 0x5BF0A0, 0xB28CFF, 0xF2F2F2};

    /** FAKE MARBLES: 4 marbles, 3 laps on a wobbly loop, then a 6 s pause and a new race. */
    public static final class Marbles extends Ticking {
        static final int N = 400; static final String[] NAMES = {"AMBER", "TEAL", "RUBY", "JADE"};
        final double[][] pts = new double[N][2]; final double len;
        final double[] s = new double[4], v = new double[4]; final int[] lap = new int[4]; final double[] fin = new double[4];
        int[] lastOrder = {0, 1, 2, 3}; double raceStart; int race = 1; final EventLog ev = new EventLog(); final Random rnd = new Random(7);
        public Marbles() {
            super("fake-marbles");
            double L = 0;
            for (int i = 0; i < N; i++) {
                double a = 2 * Math.PI * i / N, r = 1 + 0.28 * Math.sin(3 * a) + 0.12 * Math.cos(5 * a);
                pts[i][0] = 1.6 * r * Math.cos(a); pts[i][1] = r * Math.sin(a);
                if (i > 0) L += Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
            }
            len = L + Math.hypot(pts[0][0] - pts[N - 1][0], pts[0][1] - pts[N - 1][1]);
            reset();
        }
        void reset() { for (int i = 0; i < 4; i++) { s[i] = -0.05 * i; v[i] = 0.55; lap[i] = 0; fin[i] = -1; } raceStart = t(); ev.clear(); ev.add(0, "start", 0, "Race " + race + " · GO!"); }
        double[] at(double d) { double u = ((d % len) + len) % len / len * N; int i = (int) u; double k = u - i; double[] a = pts[i % N], b = pts[(i + 1) % N];
            return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, Math.atan2(b[1] - a[1], b[0] - a[0])}; }
        public String id() { return "fake-marbles"; }
        public String title() { return "FAKE MARBLES · test feed"; }
        public String version() { return "fake-1"; }
        public String stageJson() {
            StringBuilder b = new StringBuilder("{\"kind\":\"race\",\"lines\":[[");
            for (int i = 0; i <= N; i++) { if (i > 0) b.append(','); b.append(J.f(pts[i % N][0])).append(',').append(J.f(pts[i % N][1])); }
            return b.append("]],\"width\":0.12,\"floors\":null}").toString();
        }
        void tick() {
            double t = t() - raceStart; double dt = 0.066; boolean all = true;
            if (t > 0) for (int i = 0; i < 4; i++) {
                if (fin[i] >= 0) continue; all = false;
                v[i] += (rnd.nextGaussian() * 0.25 - (v[i] - 0.6) * 0.8) * dt; v[i] = Math.max(0.3, Math.min(0.9, v[i]));
                double before = s[i]; s[i] += v[i] * dt;
                if (Math.floor(s[i] / len) > Math.floor(before / len) && s[i] > 0.1) { lap[i]++; if (lap[i] >= 3) { fin[i] = t; ev.add(t, "finish", i, NAMES[i] + " finishes"); } else ev.add(t, "lap", i, NAMES[i] + " starts lap " + (lap[i] + 1)); }
            } else all = false;
            Integer[] ord = {0, 1, 2, 3};
            java.util.Arrays.sort(ord, (a, b) -> { if (fin[a] >= 0 && fin[b] >= 0) return Double.compare(fin[a], fin[b]); if (fin[a] >= 0) return -1; if (fin[b] >= 0) return 1; return Double.compare(s[b], s[a]); });
            if (ord[0] != lastOrder[0] && t > 1) ev.add(t, "lead", ord[0], NAMES[ord[0]] + " takes the lead");
            else for (int p = 1; p < 4; p++) if (ord[p] != lastOrder[p] && t > 1 && fin[ord[p]] < 0) { ev.add(t, "pass", ord[p], NAMES[ord[p]] + " up to P" + (p + 1)); break; }
            for (int p = 0; p < 4; p++) lastOrder[p] = ord[p];
            StringBuilder b = new StringBuilder("{\"kind\":\"race\",\"ver\":\"fake-1\",\"t\":").append(J.f2(t)).append(",\"laps\":3,\"ents\":[");
            for (int p = 0; p < 4; p++) { int i = ord[p]; double[] q = at(Math.max(0, s[i]));
                if (p > 0) b.append(',');
                b.append("{\"i\":").append(i).append(",\"n\":").append(J.s(NAMES[i])).append(",\"c\":").append(J.hex(COLORS[i])).append(",\"x\":").append(J.f(q[0])).append(",\"y\":").append(J.f(q[1]))
                 .append(",\"h\":").append(J.f(q[2])).append(",\"p\":").append(p + 1).append(",\"lap\":").append(Math.min(3, lap[i] + 1)).append(",\"fin\":").append(fin[i] >= 0).append('}'); }
            frame = b.append("],\"fx\":[],\"ev\":").append(ev.json()).append('}').toString();
            if (all && t > 0) { boolean wait = true; double last = 0; for (double f : fin) last = Math.max(last, f); if (t - last > 6) { race++; reset(); } }
        }
    }

    /** FAKE ARENA: 3 players wander a 4 x 2.5 room; a tag when two come close. */
    public static final class Arena extends Ticking {
        static final String[] NAMES = {"FOX", "OWL", "LYNX"};
        final double[] x = {-1.2, 1.2, 0}, y = {-0.6, 0.5, 0.8}, h = {0, 3, 1.5}; final int[] score = new int[3]; final double[] lastTag = {-9, -9, -9};
        final EventLog ev = new EventLog(); final Random rnd = new Random(11);
        public Arena() { super("fake-arena"); ev.add(0, "start", 0, "Arena open"); }
        public String id() { return "fake-arena"; }
        public String title() { return "FAKE ARENA · test feed"; }
        public String version() { return "fake-1"; }
        public String stageJson() { return "{\"kind\":\"arena\",\"rect\":[-2,-1.25,2,1.25],\"lines\":[[-2,-1.25,2,-1.25,2,1.25,-2,1.25,-2,-1.25]]}"; }
        void tick() {
            double t = t(), dt = 0.066;
            for (int i = 0; i < 3; i++) {
                h[i] += rnd.nextGaussian() * 0.35; x[i] += Math.cos(h[i]) * 0.7 * dt; y[i] += Math.sin(h[i]) * 0.7 * dt;
                if (Math.abs(x[i]) > 1.9) { x[i] = Math.signum(x[i]) * 1.9; h[i] = Math.PI - h[i]; }
                if (Math.abs(y[i]) > 1.15) { y[i] = Math.signum(y[i]) * 1.15; h[i] = -h[i]; }
            }
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) if (i != j && Math.hypot(x[i] - x[j], y[i] - y[j]) < 0.22 && t - lastTag[i] > 3) {
                lastTag[i] = t; score[i]++; ev.add(t, "tag", i, NAMES[i] + " tags " + NAMES[j]); }
            StringBuilder b = new StringBuilder("{\"kind\":\"arena\",\"ver\":\"fake-1\",\"t\":").append(J.f2(t)).append(",\"ents\":[");
            for (int i = 0; i < 3; i++) { if (i > 0) b.append(',');
                b.append("{\"i\":").append(i).append(",\"n\":").append(J.s(NAMES[i] + " " + score[i])).append(",\"c\":").append(J.hex(COLORS[i + 3])).append(",\"x\":").append(J.f(x[i])).append(",\"y\":").append(J.f(y[i])).append(",\"h\":").append(J.f(h[i])).append(",\"p\":").append(i + 1).append('}'); }
            frame = b.append("],\"fx\":[],\"ev\":").append(ev.json()).append('}').toString();
        }
    }
}
