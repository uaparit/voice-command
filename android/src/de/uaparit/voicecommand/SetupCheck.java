/*
 * Setup without Android: when it starts by itself and what arrived for the test
 * command (command, wrong key or nothing). Tested in LogicTest.
 */

package de.uaparit.voicecommand;

import java.util.concurrent.atomic.AtomicInteger;

final class SetupCheck {
    enum Result { WAITING, RECEIVED, WRONG_KEY, NOTHING }

    // With the right key the command follows the hello immediately
    static final long KEY_WAIT_MS = 5000;
    static final long NOTHING_MS = 45_000;

    private static final AtomicInteger HELLOS = new AtomicInteger();
    private static final AtomicInteger COMMANDS = new AtomicInteger();
    private static volatile long lastHello;
    private static volatile String lastPrefix;

    private SetupCheck() {
    }

    static void hello(long now, String keyPrefix) {
        lastHello = now;
        lastPrefix = keyPrefix;
        HELLOS.incrementAndGet();
    }

    /** Self-test and the version query when the watch app starts are not commands: their hello does not count. */
    static void ignoreHello() {
        HELLOS.decrementAndGet();
    }

    static void command() {
        COMMANDS.incrementAndGet();
    }

    static int hellos() { return HELLOS.get(); }
    static int commands() { return COMMANDS.get(); }
    static long lastHello() { return lastHello; }
    static String lastPrefix() { return lastPrefix; }

    /** Does the key start sent along not match? Unknown (null): false. */
    static boolean keyMismatch(String watchPrefix, String key) {
        return watchPrefix != null && (watchPrefix.isEmpty() || !key.startsWith(watchPrefix));
    }

    /** Freshly installed; anyone who already switched the service on (update) does not get it. */
    static boolean showOnStart(boolean done, boolean serviceEnabled) {
        return !done && !serviceEnabled;
    }

    static Result result(int hellosAtStart, int hellos, int commandsAtStart, int commands,
                         long lastHello, long startedAt, long now) {
        if (commands > commandsAtStart) {
            return Result.RECEIVED;
        }
        if (hellos > hellosAtStart) {
            return now - lastHello > KEY_WAIT_MS ? Result.WRONG_KEY : Result.WAITING;
        }
        return now - startedAt > NOTHING_MS ? Result.NOTHING : Result.WAITING;
    }
}
