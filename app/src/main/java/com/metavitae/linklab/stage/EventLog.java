package com.metavitae.linklab.stage;

import java.util.ArrayDeque;

/** The newest events of one competition, each with a growing number so the page never shows one twice. */
final class EventLog {
    private final ArrayDeque<String> list = new ArrayDeque<>();
    private int next = 1;

    /** kind: lead, pass, lap, hit, out, finish, start, tag. who: the entity index it is about (the follow camera goes there). */
    synchronized void add(double t, String kind, int who, String text) {
        list.addLast("{\"n\":" + (next++) + ",\"t\":" + J.f2(t) + ",\"k\":" + J.s(kind) + ",\"who\":" + who + ",\"txt\":" + J.s(text) + "}");
        while (list.size() > 12) list.removeFirst();
    }
    synchronized void clear() { list.clear(); }
    synchronized String json() { return "[" + String.join(",", list) + "]"; }
}
