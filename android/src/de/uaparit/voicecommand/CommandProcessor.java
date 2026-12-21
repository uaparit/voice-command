/*
 * Answers the watch app's requests: recognizes the command, executes it or keeps it
 * until confirmed (60 s). Responses: 200 executed, 202 confirmation needed (lines: id,
 * kind, head, text), 422 nothing executed. Texts in the language of the request (I18n).
 * No Android, tested in LogicTest.
 */

package de.uaparit.voicecommand;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class CommandProcessor {

    public interface Actions {
        boolean call(String number);
        // Returns String: null on success, else an error message; hangup() NO_CALL without a call
        String sms(String number, String message);
        String signal(String number, String message);
        String hangup();
        String ring();
        boolean stopRing();
        String flashlight(boolean on);
        String remind(long atMillis, String text);
        String note(String list, String text);
        String newList(String name);
    }

    public interface Config {
        Map<String, String> contacts();
        List<String> noteLists();
        boolean testMode();

        /** Times of the scheduled reminders if they ring on the watch; otherwise null. */
        default List<Long> watchReminderTimes() {
            return null;
        }
    }

    // Pebble: at most 8 wakeups per app, at least 1 minute apart
    public static final int MAX_WATCH_REMINDERS = 8;
    public static final int MAX_REMINDER_CHARS = 140;
    private static final long WATCH_REMINDER_GAP_MS = 60_000;

    public static final long CONFIRM_TIMEOUT_MS = 60_000;
    // The watch must be able to show everything that goes out after confirmation
    private static final int MAX_PREVIEW_BYTES = 1000;
    public static final String PATH = "/command";
    public static final String CONFIRM_SUFFIX = "/confirm";
    // Two-step mode: first the target (kind + recipient / time), then the content
    public static final String TARGET_SUFFIX = "/target";
    public static final String BODY_SUFFIX = "/body";
    public static final String HANGUP_SUFFIX = "/hangup";
    public static final String STOP_SUFFIX = "/stop";
    public static final String SELF_TEST_SUFFIX = "/selftest";
    public static final String VERSION_SUFFIX = "/version";
    public static final String REMINDERS_SUFFIX = "/reminders";
    public static final String REMINDER_STATUS_SUFFIX = "/reminder";
    public static final String REMINDER_STOP_SUFFIX = "/reminder-stop";
    // First response line; in the body because custom headers and status 201 do not reach PKJS
    public static final String CALL_MARKER = "call";
    public static final String HANGUP_MARKER = "hangup";
    public static final String FIND_MARKER = "find";
    public static final String STOP_MARKER = "stopped";
    // No call or no ringing any more: not an error for the watch
    public static final String GONE_MARKER = "gone";
    public static final String NO_CALL = "no call";

    // Name = kind in the preview (PKJS: KINDS)
    private enum Type { SMS, SIGNAL, REMINDER, NOTE, LIST, CALL }

    private static final class Pending {
        final Type type;
        final String name;
        final String number;
        final String message;
        final long expires;
        final long remindAt;

        Pending(Type type, String name, String number, String message, long expires, long remindAt) {
            this.type = type;
            this.name = name;
            this.number = number;
            this.message = message;
            this.expires = expires;
            this.remindAt = remindAt;
        }
    }

    private final Config config;
    private final Actions actions;
    private final Supplier<Long> clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    // Two-step targets awaiting their content; kept until confirmed content or expiry
    private final Map<String, Pending> targets = new ConcurrentHashMap<>();
    // Per thread: actions run without a lock so Signal does not delay hanging up
    private final ThreadLocal<String> lastLog = ThreadLocal.withInitial(() -> "");

    public CommandProcessor(Config config, Actions actions, Supplier<Long> clock) {
        this.config = config;
        this.actions = actions;
        this.clock = clock;
    }

    public String lastLog() {
        return lastLog.get();
    }

    public LocalHttpServer.Response handle(String path, String body) {
        if (path.equals(PATH)) {
            return command(body);
        }
        if (path.equals(PATH + CONFIRM_SUFFIX)) {
            return confirm(body.trim());
        }
        if (path.equals(PATH + TARGET_SUFFIX)) {
            return target(body);
        }
        if (path.equals(PATH + BODY_SUFFIX)) {
            return body(body);
        }
        if (path.equals(PATH + HANGUP_SUFFIX)) {
            return hangup();
        }
        if (path.equals(PATH + STOP_SUFFIX)) {
            return stopRing();
        }
        if (path.equals(PATH + SELF_TEST_SUFFIX)) {
            lastLog.set(I18n.t("✓ Selbsttest erfolgreich", "✓ Self-test passed"));
            return new LocalHttpServer.Response(200, "OK");
        }
        return new LocalHttpServer.Response(404, "Wrong path");
    }

    private LocalHttpServer.Response askCall(CommandHandler.Command c) {
        return ask(new Pending(Type.CALL, c.name, c.number, null, deadline(), 0),
                I18n.t("Anruf ", "Call ") + c.name, c.name, c.number);
    }

    private LocalHttpServer.Response command(String text) {
        boolean test = config.testMode();
        LocalDateTime now = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.get()), ZoneId.systemDefault());
        ReminderParser.Result reminder = ReminderParser.parse(text, now);
        if (reminder != null) {
            return reminder(reminder, now);
        }
        CommandHandler.Command c = new CommandHandler(config.contacts(), config.noteLists()).parse(text);
        switch (c.kind) {
            case CALL: {
                if (RequestOptions.current().confirmCalls) {
                    return askCall(c);
                }
                boolean ok = test || actions.call(c.number);
                if (!ok) {
                    return log(422, I18n.t("Anruf fehlgeschlagen", "Call failed"));
                }
                log(200, prefix(test) + I18n.t(c.name + " klingelt", "Calling " + c.name));
                return marked(CALL_MARKER, new LocalHttpServer.Response(200, prefix(test) + c.name));
            }
            case CALL_ASK:
                return askCall(c);
            case SMS:
            case SIGNAL: {
                boolean signal = c.kind == CommandHandler.Kind.SIGNAL;
                return ask(new Pending(signal ? Type.SIGNAL : Type.SMS, c.name, c.number, c.message, deadline(), 0),
                        (signal ? "Signal" : "SMS") + I18n.t(" an ", " to ") + c.name, c.name, c.message);
            }
            case NOTE:
                return ask(new Pending(Type.NOTE, c.name, null, c.message, deadline(), 0),
                        I18n.t("Notiz in ", "Note in ") + c.name, c.name, c.message);
            case NEW_LIST:
                return ask(new Pending(Type.LIST, c.name, null, null, deadline(), 0),
                        I18n.t("Neue Liste ", "New list ") + c.name, "", c.name);
            case NO_LIST:
                return rejected(I18n.t("Liste unbekannt", "Unknown list"), text);
            case NO_LIST_NAME:
                return log(422, I18n.t("Kein Listenname", "No list name"));
            case LIST_EXISTS:
                return log(422, I18n.t("Liste gibt es schon", "List already exists"));
            case FIND_PHONE: {
                String error = test ? null : actions.ring();
                if (error != null) {
                    return log(422, error);
                }
                return marked(FIND_MARKER, log(200, prefix(test) + I18n.t("Handy klingelt", "Phone is ringing")));
            }
            case FLASHLIGHT_ON:
            case FLASHLIGHT_OFF: {
                boolean on = c.kind == CommandHandler.Kind.FLASHLIGHT_ON;
                String error = test ? null : actions.flashlight(on);
                if (error != null) {
                    return log(422, error);
                }
                return log(200, prefix(test) + (on ? I18n.t("Taschenlampe an", "Flashlight on")
                                                   : I18n.t("Taschenlampe aus", "Flashlight off")));
            }
            case OTHER_MESSENGER:
                return log(422, I18n.t(c.message + " geht nicht, nur SMS und Signal",
                        c.message + " is not supported, only SMS and Signal"));
            case NO_CONTACT:
                return rejected(I18n.t("Kontakt unbekannt", "Unknown contact"), text);
            case NO_MESSAGE:
                return log(422, I18n.t("Kein Text für ", "No text for ") + c.name);
            case NO_NOTE_TEXT:
                return log(422, I18n.t("Kein Text für die Notiz", "No text for the note"));
            default:
                return rejected(I18n.t("Unbekannter Befehl", "Unknown command"), text);
        }
    }

    private LocalHttpServer.Response reminder(ReminderParser.Result r, LocalDateTime now) {
        if (r.error != null) {
            return log(422, r.error);
        }
        if (r.text.codePointCount(0, r.text.length()) > MAX_REMINDER_CHARS) {
            return log(422, I18n.t("Text zu lang (max. 140)", "Text too long (max. 140)"));
        }
        String time = ReminderParser.describe(r.when, now);
        long at = r.when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        String error = watchReminderError(config.watchReminderTimes(), at);
        if (error != null) {
            return log(422, error);
        }
        return ask(new Pending(Type.REMINDER, time, null, r.text, deadline(), at),
                I18n.t("Erinnerung ", "Reminder ") + time, time, r.text);
    }

    // Step 1: recognize kind + recipient (SMS/Signal) or time (reminder) or list (note) and show it.
    // If the content was spoken too, go straight to the normal confirmation. Everything else
    // (calls, find my phone, lists, errors) behaves like a single-step command.
    private LocalHttpServer.Response target(String text) {
        LocalDateTime now = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.get()), ZoneId.systemDefault());
        ReminderParser.Result r = ReminderParser.parseTarget(text, now);
        if (r != null) {
            if (r.error != null) {
                return log(422, r.error);
            }
            String time = ReminderParser.describe(r.when, now);
            long at = r.when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            String error = watchReminderError(config.watchReminderTimes(), at);
            if (error != null) {
                return log(422, error);
            }
            String head = I18n.t("Erinnerung ", "Reminder ") + time;
            return r.text.isEmpty()
                    ? askTarget(new Pending(Type.REMINDER, time, null, null, deadline(), at), time)
                    : ask(new Pending(Type.REMINDER, time, null, r.text, deadline(), at), head, time, r.text);
        }
        CommandHandler.Command c = new CommandHandler(config.contacts(), config.noteLists()).parseTarget(text);
        switch (c.kind) {
            case SMS:
            case SIGNAL: {
                boolean signal = c.kind == CommandHandler.Kind.SIGNAL;
                Type type = signal ? Type.SIGNAL : Type.SMS;
                String head = (signal ? "Signal" : "SMS") + I18n.t(" an ", " to ") + c.name;
                return c.message == null
                        ? askTarget(new Pending(type, c.name, c.number, null, deadline(), 0), I18n.t("An ", "To ") + c.name)
                        : ask(new Pending(type, c.name, c.number, c.message, deadline(), 0), head, c.name, c.message);
            }
            case NOTE: {
                String head = I18n.t("Notiz in ", "Note in ") + c.name;
                return c.message == null
                        ? askTarget(new Pending(Type.NOTE, c.name, null, null, deadline(), 0), I18n.t("In ", "In ") + c.name)
                        : ask(new Pending(Type.NOTE, c.name, null, c.message, deadline(), 0), head, c.name, c.message);
            }
            default:
                return command(text);
        }
    }

    // Step 2: "<targetId>\n<content>". The target stays so the content can be repeated.
    private LocalHttpServer.Response body(String raw) {
        int nl = raw.indexOf('\n');
        String id = (nl < 0 ? raw : raw.substring(0, nl)).trim();
        String content = nl < 0 ? "" : raw.substring(nl + 1).trim();
        expireTargets();
        Pending t = targets.get(id);
        if (t == null) {
            return log(422, I18n.t("Abgelaufen, bitte neu sprechen", "Expired, please speak again"));
        }
        targets.put(id, new Pending(t.type, t.name, t.number, null, deadline(), t.remindAt));
        if (content.isEmpty()) {
            return log(422, I18n.t("Nichts verstanden", "Nothing understood"));
        }
        switch (t.type) {
            case REMINDER:
                if (content.codePointCount(0, content.length()) > MAX_REMINDER_CHARS) {
                    return log(422, I18n.t("Text zu lang (max. 140)", "Text too long (max. 140)"));
                }
                return ask(new Pending(Type.REMINDER, t.name, null, content, deadline(), t.remindAt),
                        I18n.t("Erinnerung ", "Reminder ") + t.name, t.name, content);
            case NOTE:
                return ask(new Pending(Type.NOTE, t.name, null, content, deadline(), 0),
                        I18n.t("Notiz in ", "Note in ") + t.name, t.name, content);
            case SIGNAL:
                return ask(new Pending(Type.SIGNAL, t.name, t.number, content, deadline(), 0),
                        "Signal" + I18n.t(" an ", " to ") + t.name, t.name, content);
            default:
                return ask(new Pending(Type.SMS, t.name, t.number, content, deadline(), 0),
                        "SMS" + I18n.t(" an ", " to ") + t.name, t.name, content);
        }
    }

    private LocalHttpServer.Response askTarget(Pending p, String head) {
        String line = oneLine(head);
        if (tooLong(line)) {
            return log(422, I18n.t("Text zu lang, bitte kürzer", "Text too long, please shorten"));
        }
        expireTargets();
        String id = newId();
        targets.put(id, p);
        lastLog.set("? " + head + I18n.t(" (Ziel)", " (target)"));
        return new LocalHttpServer.Response(202, id + "\n" + p.type.name().toLowerCase(Locale.ROOT) + "\n" + line);
    }

    static String watchReminderError(List<Long> times, long at) {
        if (times == null) {
            return null;
        }
        if (times.size() >= MAX_WATCH_REMINDERS) {
            return I18n.t("Maximum erreicht (8)", "Maximum reached (8)");
        }
        for (long t : times) {
            if (Math.abs(t - at) < WATCH_REMINDER_GAP_MS) {
                return I18n.t("Zeit schon belegt", "Time already taken");
            }
        }
        return null;
    }

    private LocalHttpServer.Response ask(Pending p, String what, String head, String text) {
        if (tooLong(head + text)) {
            return log(422, I18n.t("Text zu lang, bitte kürzer", "Text too long, please shorten"));
        }
        expire();
        String id = newId();
        pending.put(id, p);
        lastLog.set("? " + what + I18n.t(" wartet auf Bestätigung", " awaiting confirmation"));
        return new LocalHttpServer.Response(202, id + "\n" + p.type.name().toLowerCase(Locale.ROOT) + "\n"
                + oneLine(head) + "\n" + oneLine(text));
    }

    private static String oneLine(String text) {
        return text.replaceAll("[\r\n]+", " ");
    }

    private LocalHttpServer.Response confirm(String id) {
        expire();
        Pending p = pending.remove(id);
        if (p == null) {
            return log(422, I18n.t("Abgelaufen, bitte neu sprechen", "Expired, please speak again"));
        }
        boolean test = config.testMode();
        switch (p.type) {
            case REMINDER: {
                // Another one may have been added in the minute before confirmation
                String error = watchReminderError(config.watchReminderTimes(), p.remindAt);
                if (error != null) {
                    return log(422, error);
                }
                return done(test ? null : actions.remind(p.remindAt, p.message), test,
                        I18n.t("Erinnerung " + p.name + " gespeichert", "Reminder " + p.name + " saved"), "");
            }
            case NOTE:
                return done(test ? null : actions.note(p.name, p.message), test,
                        I18n.t("Notiz in " + p.name + " gespeichert", "Note saved in " + p.name), "");
            case LIST:
                return done(test ? null : actions.newList(p.name), test,
                        I18n.t("Liste " + p.name + " angelegt", "List " + p.name + " created"), "");
            case CALL: {
                if (!test && !actions.call(p.number)) {
                    return log(422, I18n.t("Anruf fehlgeschlagen", "Call failed"));
                }
                log(200, prefix(test) + I18n.t(p.name + " klingelt", "Calling " + p.name));
                return marked(CALL_MARKER, new LocalHttpServer.Response(200, prefix(test) + p.name));
            }
            case SIGNAL:
                return done(test ? null : actions.signal(p.number, p.message), test,
                        I18n.t("Signal an " + p.name + " gesendet", "Signal to " + p.name + " sent"), "Signal: ");
            default:
                return done(test ? null : actions.sms(p.number, p.message), test,
                        I18n.t("SMS an " + p.name + " gesendet", "SMS to " + p.name + " sent"), "");
        }
    }

    private LocalHttpServer.Response done(String error, boolean test, String success, String errorPrefix) {
        return error == null ? log(200, prefix(test) + success) : log(422, errorPrefix + error);
    }

    private LocalHttpServer.Response hangup() {
        boolean test = config.testMode();
        String error = test ? null : actions.hangup();
        if (NO_CALL.equals(error)) {
            return marked(GONE_MARKER, log(422, I18n.t("Kein Anruf aktiv", "No active call")));
        }
        return marked(HANGUP_MARKER, log(error == null ? 200 : 422,
                error == null ? prefix(test) + I18n.t("Aufgelegt", "Hung up") : error));
    }

    private LocalHttpServer.Response stopRing() {
        boolean test = config.testMode();
        if (!test && !actions.stopRing()) {
            return marked(GONE_MARKER, log(422, I18n.t("Klingelt nicht", "Not ringing")));
        }
        return marked(STOP_MARKER, log(200, prefix(test) + I18n.t("Klingeln gestoppt", "Ringing stopped")));
    }

    private static LocalHttpServer.Response marked(String marker, LocalHttpServer.Response r) {
        return new LocalHttpServer.Response(r.status, marker + "\n" + r.text);
    }

    private static boolean tooLong(String preview) {
        return preview.getBytes(StandardCharsets.UTF_8).length > MAX_PREVIEW_BYTES;
    }

    private long deadline() {
        return clock.get() + CONFIRM_TIMEOUT_MS;
    }

    private String newId() {
        return Long.toString(random.nextLong() & Long.MAX_VALUE, 36);
    }

    private void expire() {
        long now = clock.get();
        pending.values().removeIf(p -> p.expires < now);
    }

    private void expireTargets() {
        long now = clock.get();
        targets.values().removeIf(p -> p.expires < now);
    }

    private static String prefix(boolean test) {
        return test ? "(Test) " : "";
    }

    /** Only the app's log shows the recognized text. */
    private LocalHttpServer.Response rejected(String reply, String text) {
        LocalHttpServer.Response r = log(422, reply);
        lastLog.set(lastLog.get() + ": „" + text + "“" + unusualChars(text));
        return r;
    }

    static String unusualChars(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().filter(c -> c > 0xFF).distinct().limit(8)
                .forEach(c -> sb.append(String.format(" U+%04X", c)));
        return sb.length() == 0 ? "" : " (Zeichen:" + sb + ")";
    }

    private LocalHttpServer.Response log(int status, String reply) {
        lastLog.set((status == 200 ? "✓ " : "✗ ") + reply);
        return new LocalHttpServer.Response(status, reply);
    }
}
