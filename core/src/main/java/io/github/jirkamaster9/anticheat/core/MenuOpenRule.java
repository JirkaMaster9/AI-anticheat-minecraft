package io.github.jirkamaster9.anticheat.core;

/**
 * Finds actions in the world while the client certainly still shows a menu.
 *
 * <p>A click in a menu shows that a menu is open. The client closes it with a message, unless the server closed or
 * replaced it. Until the client has certainly seen that, a click proves nothing, because it may be from before.
 */
public final class MenuOpenRule {
    private boolean open;
    private boolean serverClosing;

    /** The server sent something that takes the menu away without an answer from the client. */
    public void serverClosed() {
        this.open = false;
        this.serverClosing = true;
    }

    /** The client has certainly handled the newest of those messages. */
    public void serverCloseSeen() {
        this.serverClosing = false;
    }

    public void menuClicked() {
        this.open = !this.serverClosing;
    }

    public void clientClosed() {
        this.open = false;
    }

    /** Returns true when an action in the world is impossible now. Counts one menu only once. */
    public boolean acted() {
        boolean impossible = this.open;
        this.open = false;
        return impossible;
    }

    /** For the proof: all that the rule remembers. */
    int state() {
        return (this.open ? 1 : 0) + (this.serverClosing ? 2 : 0);
    }

    static MenuOpenRule of(int state) {
        MenuOpenRule rule = new MenuOpenRule();
        rule.open = (state & 1) != 0;
        rule.serverClosing = (state & 2) != 0;
        return rule;
    }
}
