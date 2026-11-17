package com.metavitae.linklab.stage;

/**
 * One competition the broadcast page can show. A game (or a fake one) fills it; the page only reads it.
 * One-way by design: nothing on the page can reach back into a game through this.
 */
public interface Feed {
    /** Short id, stable while the competition runs (also the vote key). */
    String id();
    /** Shown name, e.g. "SIX SUNS GP · KB2007". */
    String title();
    /** The game's own version tag, sent with every frame, so the page knows if its replica still matches. */
    String version();
    /** Where it is drawn: the track or arena, sent once (JSON). May be null until known. */
    String stageJson();
    /** Where everyone is now and the newest events (JSON), or null if nothing yet. */
    String frameJson();
    /** Heard from in the last few seconds. */
    boolean alive();
    void stop();
}
