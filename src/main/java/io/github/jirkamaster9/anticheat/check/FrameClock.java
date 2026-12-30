package io.github.jirkamaster9.anticheat.check;

import java.util.ArrayDeque;

/**
 * Finds a time that the player's newest mouse input is certainly not older than.
 *
 * <p>The vanilla client works in frames: it answers pings, runs its ticks, applies mouse movement, and then reads new
 * mouse and key events. So if a tick end lies between two ping answers, they belong to different frames. A click was
 * pressed after the previous frame answered its pings, even when the game froze and handles many clicks at once. A
 * drag is noticed after its own frame answered its pings, and at most one slot per frame.
 */
final class FrameClock {
    private static final int MAX_WAITING = 2400;

    private record Ping(int id, double sentAt) {
    }

    private final ArrayDeque<Ping> waiting = new ArrayDeque<>();
    /** Send time of the newest answered ping, and of the newest one that surely belongs to an earlier frame. */
    private double newest = Double.NEGATIVE_INFINITY;
    private double previous = Double.NEGATIVE_INFINITY;
    private boolean ticked;

    void sending(int id, double now) {
        this.waiting.add(new Ping(id, now));
        if (this.waiting.size() > MAX_WAITING) {
            this.waiting.poll();
        }
    }

    void answered(int id) {
        double sentAt = Double.NaN;
        while (!this.waiting.isEmpty() && this.waiting.peek().id <= id) {
            Ping ping = this.waiting.poll();
            if (ping.id == id) {
                sentAt = ping.sentAt;
            }
        }
        if (Double.isNaN(sentAt)) {
            // Another mod's ping, or one that is no longer remembered.
            return;
        }
        if (this.ticked) {
            this.ticked = false;
            this.previous = this.newest;
        }
        this.newest = sentAt;
    }

    void tickEnded() {
        this.ticked = true;
    }

    double inputNotBefore() {
        return this.previous;
    }
}
