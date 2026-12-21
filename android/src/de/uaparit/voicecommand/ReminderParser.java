/*
 * Understands "Remind me at 6 pm ..." in German and English: time, duration
 * ("in 20 minutes"), day, weekday, date and time of day, without a time a default time.
 * The sentence must start like that, the first time phrase counts. No Android, tested in LogicTest.
 */

package de.uaparit.voicecommand;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReminderParser {

    public static final class Result {
        public final LocalDateTime when;
        public final String text;
        public final String error;

        Result(LocalDateTime when, String text, String error) {
            this.when = when;
            this.text = text;
            this.error = error;
        }
    }

    private static final String B = "(?<![\\p{L}0-9])";
    private static final String E = "(?![\\p{L}0-9])";
    private static final String WORD = "([\\p{L}0-9]+)";
    private static final String AT = "(?:um|gegen|at)\\s+";

    private static final Pattern TRIGGER = Pattern.compile("(?iu)^\\s*(?:(?:bitte|please|hey|ok|okay)[,\\s]+)?"
            + "(?:erinner\\p{L}*\\s+mich|remind\\s+me|(?:set|create|add)\\s+(?:a\\s+)?reminder"
            + "|(?:neue\\s+|eine\\s+)?erinnerung|reminder"
            + "|(?:neu\\p{L}*\\s+|ein\\s+|eine\\s+|new\\s+|set\\s+(?:an?\\s+)?)?(alarm|wecker)"
            + "|denke?\\s+(?:dran|daran)|vergiss\\s+nicht"
            + "|don['’]?t\\s+(?:let\\s+me\\s+)?forget)" + E + "[\\s,:]*");

    private static final Pattern FIXED_DURATION = Pattern.compile("(?iu)" + B + "in\\s+(?:"
            + "(?:(?:einer|ner)\\s+)?(halben\\s+stunde)|half\\s+an\\s+hour"
            + "|(anderthalb|eineinhalb)\\s+stunden|an\\s+hour\\s+and\\s+a\\s+half|(?:einer|ner)\\s+(viertel\\s*stunde)"
            + "|(?:ein\\s+paar|a\\s+couple\\s+of|a\\s+few)\\s+(min)\\p{L}*)" + E);
    private static final String UNIT = "(minuten?|mins?|minutes?|stunden?|std|h|hours?|hrs?|tagen?|days?)";
    private static final Pattern DURATION = Pattern.compile("(?iu)" + B + "in\\s+(\\d+|\\p{L}+)\\s*" + UNIT + E
            + "(?:\\s+(?:und\\s+|and\\s+)?(\\d+|\\p{L}+)\\s*(minuten?|mins?|minutes?)" + E + ")?");

    // German "halb sieben" = 6:30, but English "half six" = 6:30 and "half seven" = 7:30; "dreiviertel sieben" = 6:45
    private static final Pattern HALF = Pattern.compile("(?iu)" + B + "(?:(?:um|gegen|at)\\s+)?"
            + "(halb|half|dreiviertel|viertel)\\s+" + WORD + E + "(?:\\s+uhr" + E + ")?");
    private static final Pattern RELATIVE = Pattern.compile("(?iu)" + B + "(" + AT + ")?" + WORD
            + "(?:\\s+(?:minuten?|minutes?))?\\s+(nach|vor|past|after|to|before)\\s+" + WORD + E
            + "(?:\\s+uhr" + E + ")?");
    private static final Pattern DIGITAL = Pattern.compile("(?iu)" + B + "(?:" + AT + ")?(\\d{1,2})[:.](\\d{2})" + E
            + "(?:\\s*uhr" + E + ")?(?:\\s*(a\\.m\\.?|p\\.m\\.?|am|pm)" + E + ")?");
    private static final Pattern WITH_UHR = Pattern.compile("(?iu)" + B + "(?:" + AT + ")?" + WORD + "\\s+uhr" + E
            + "(?:\\s+" + WORD + E + ")?");
    private static final Pattern AM_PM = Pattern.compile("(?iu)" + B + "(at\\s+)?(\\d{1,2}|\\p{L}+)\\s*"
            + "(a\\.m\\.?|p\\.m\\.?|am|pm)" + E);
    private static final Pattern PLAIN = Pattern.compile("(?iu)" + B + AT + WORD + E + "(?:\\s+o['’]?clock" + E + ")?");

    private static final String DAY_WORDS = "uebermorgen|übermorgen|morgen|heute|the\\s+day\\s+after\\s+tomorrow"
            + "|tomorrow|today|tonight";
    private static final String DAYTIME_ADVERBS = "morgens|früh|frueh|vormittags|mittags|nachmittags|abends|nachts"
            + "|in\\s+the\\s+morning|in\\s+the\\s+afternoon|in\\s+the\\s+evening|at\\s+night"
            + "|this\\s+morning|this\\s+afternoon|this\\s+evening";
    // Before the time also as a noun: "heute Abend um 8"; after it, it is often already the message
    private static final Pattern BEFORE = Pattern.compile("(?iu)" + B + "(" + DAY_WORDS + "|" + DAYTIME_ADVERBS
            + "|vormittag|mittag|nachmittag|abend|nacht|morning|afternoon|evening)[\\s,]*$");
    private static final Pattern AFTER = Pattern.compile("(?iu)^[\\s,]*(" + DAY_WORDS + "|" + DAYTIME_ADVERBS + ")" + E);
    private static final Pattern HEAD_DAY = Pattern.compile("(?iu)^(" + DAY_WORDS + ")" + E + "[\\s,]*");
    // Without a time: "morgen", "heute Abend", "tomorrow morning" with a default time (DEFAULT_HOURS)
    private static final Pattern DAYPART = Pattern.compile("(?iu)" + B + "("
            + DAYTIME_ADVERBS + "|vormittag|mittag|nachmittag|abend|nacht|morning|afternoon|evening|night"
            + "|(?:at\\s+)?noon)" + E);
    private static final Pattern DAY_ONLY = Pattern.compile("(?iu)" + B + "(" + DAY_WORDS + ")" + E);
    private static final int DAY_DEFAULT_HOUR = 9;
    private static final String WEEKDAYS = "montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag"
            + "|monday|tuesday|wednesday|thursday|friday|saturday|sunday";
    // "Montagabend", "Montag morgen" (here "morgen" is not the next day); "montags", "jeden Montag" repeat
    private static final Pattern WEEKDAY = Pattern.compile("(?iu)" + B + "(?:(am|on|diesen|this|kommenden|coming"
            + "|nächsten|naechsten|next|jeden|jede|every)\\s+)?(" + WEEKDAYS + ")(s)?"
            + "(morgen|früh|frueh|vormittag|mittag|nachmittag|abend|nacht)?" + E + "(?:\\s+(morgen)" + E + ")?");
    private static final String MONTHS = "januar|jänner|jaenner|februar|feber|märz|maerz|april|mai|juni|juli|august"
            + "|september|oktober|november|dezember|january|february|march|may|june|july|october|december"
            + "|jan|feb|mar|apr|jun|jul|aug|sept|sep|okt|oct|nov|dez|dec";
    private static final Pattern DATE_DAY_MONTH = Pattern.compile("(?iu)" + B + "(?:(?:am|zum|on)\\s+)?(?:the\\s+)?"
            + "(\\d{1,2})(?:\\.|st|nd|rd|th)?\\s+(?:of\\s+)?(" + MONTHS + ")" + E + "\\.?(?:\\s+(\\d{4})" + E + ")?");
    private static final Pattern DATE_MONTH_DAY = Pattern.compile("(?iu)" + B + "(?:on\\s+)?(" + MONTHS + ")" + E
            + "\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?" + E + "(?:,?\\s+(\\d{4})" + E + ")?");
    // Only with "am"/"on" before it, otherwise "um 8.10." would be October 8th
    private static final Pattern DATE_NUMBERS = Pattern.compile("(?iu)" + B + "(?:am|zum|den|on)\\s+(\\d{1,2})\\.\\s?"
            + "(\\d{1,2})\\.(?:\\s?(\\d{4}|\\d{2})" + E + ")?");
    // Ordinals as words, as dictation writes them: "am dreissigsten zwoelften", "the thirtieth of December"
    private static final Pattern WORD_DATE = Pattern.compile("(?iu)" + B + "(?:(am|zum|den|on)\\s+)?(?:the\\s+)?"
            + "(\\p{L}+(?:-\\p{L}+)?)\\s+(?:of\\s+)?(\\p{L}+)" + E + "\\.?(?:\\s+(\\d{4})" + E + ")?");
    private static final Pattern MONTH_WORD_DAY = Pattern.compile("(?iu)" + B + "(?:on\\s+)?(" + MONTHS + ")" + E
            + "\\s+(?:the\\s+)?(\\p{L}+(?:-\\p{L}+)?)" + E + "(?:,?\\s+(\\d{4})" + E + ")?");
    private static final Pattern MONTH_NAME = Pattern.compile("(?iu)" + MONTHS);
    private static final Pattern ORDINAL_DE = Pattern.compile("(?iu)^(\\p{L}+?)(s?te)[nrsm]?$");
    private static final Map<String, Integer> ORDINALS = new HashMap<>();
    private static final Pattern UNSUPPORTED = Pattern.compile("(?iu)" + B + "(?:wochenende|weekend"
            + "|(?:nächste|naechste|kommende)\\s+woche|next\\s+week)" + E);
    private static final String[] DAY_NAMES_DE = {"Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"};

    private static final Pattern INFINITIVE_ZU = Pattern.compile("(?iu)(^|\\s)(an|auf|aus|ein|mit|ab|weg|zurück"
            + "|vor|nach|los|heim|her|hin|durch|um)zu(\\p{L}{2,}n)$");
    private static final List<String> ARTICLES = Arrays.asList("a", "an", "ein", "eine", "einer", "einem", "einen");
    private static final Map<String, Integer> NUMBERS = new HashMap<>();
    private static final Pattern COMPOUND = Pattern.compile("(ein|zwei|drei|vier|fünf|fuenf|sechs|sieben|acht|neun)"
            + "und(zwanzig|dreißig|dreissig|vierzig|fünfzig|fuenfzig)");

    static {
        String[] de = {"null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf",
            "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn", "zwanzig"};
        String[] en = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
            "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty"};
        for (int i = 0; i < de.length; i++) {
            NUMBERS.put(de[i], i);
            NUMBERS.put(en[i], i);
        }
        NUMBERS.put("fuenf", 5);
        NUMBERS.put("zwoelf", 12);
        NUMBERS.put("fuenfzehn", 15);
        NUMBERS.put("dreißig", 30);
        NUMBERS.put("dreissig", 30);
        NUMBERS.put("vierzig", 40);
        NUMBERS.put("fünfzig", 50);
        NUMBERS.put("fuenfzig", 50);
        NUMBERS.put("thirty", 30);
        NUMBERS.put("forty", 40);
        NUMBERS.put("fifty", 50);
        NUMBERS.put("ein", 1);
        String[][] ordinals = {{"er", "1"}, {"drit", "3"}, {"sieb", "7"}, {"siebent", "7"}, {"ach", "8"},
            {"first", "1"}, {"second", "2"}, {"third", "3"}, {"fifth", "5"}, {"eighth", "8"}, {"ninth", "9"},
            {"twelfth", "12"}};
        for (String[] o : ordinals) {
            ORDINALS.put(o[0], Integer.parseInt(o[1]));
        }
    }

    private static final class Span {
        final int start;
        final int end;
        final long minutes;
        final int hour;
        final int minute;
        final boolean fixed;  // cannot also mean 12 hours later
        final boolean endOfDay;  // "24 Uhr": midnight of the next day

        Span(int start, int end, long minutes, int hour, int minute, boolean fixed, boolean endOfDay) {
            this.start = start;
            this.end = end;
            this.minutes = minutes;
            this.hour = hour;
            this.minute = minute;
            this.fixed = fixed;
            this.endOfDay = endOfDay;
        }
    }

    private ReminderParser() {
    }

    public static Result parse(String text, LocalDateTime now) {
        return parse(text, now, false);
    }

    /** Like parse, but accepts an empty message (two-step target: time only). */
    public static Result parseTarget(String text, LocalDateTime now) {
        return parse(text, now, true);
    }

    private static Result parse(String text, LocalDateTime now, boolean allowEmptyText) {
        Matcher trigger = TRIGGER.matcher(text);
        if (!trigger.find()) {
            return null;
        }
        String alarm = trigger.group(1);  // "Alarm"/"Wecker": its own text when nothing else is said
        String rest = text.substring(trigger.end()).replace('\n', ' ');

        Integer dayOffset = null;
        Daytime daytime = new Daytime();
        Matcher head = HEAD_DAY.matcher(rest);
        if (head.find()) {
            dayOffset = applyWord(head.group(1), null, daytime);
            rest = rest.substring(head.end());
        }

        Span span = findTime(rest);
        boolean weekRoll = false;
        // With a duration a day belongs to the message: "in 10 Minuten an das Meeting am Montag"
        if (span == null || span.minutes < 0) {
            LocalDate today = now.toLocalDate();
            Day day = findDay(rest, today);
            if (day != null) {
                if (day.error != null) {
                    return new Result(null, null, day.error);
                }
                if (day.date.isBefore(today)) {
                    return new Result(null, null, I18n.t("Zeit liegt in der Vergangenheit", "Time is in the past"));
                }
                rest = rest.substring(0, day.start) + day.replacement + rest.substring(day.end);
                dayOffset = (int) ChronoUnit.DAYS.between(today, day.date);
                weekRoll = day.weekRoll;
                span = findTime(rest);
            }
            if (UNSUPPORTED.matcher(rest).find()) {
                return new Result(null, null, I18n.t("Lieber Wochentag sagen", "Say a weekday instead"));
            }
        }
        if (span == null) {
            span = defaultTime(rest, dayOffset != null);
            if (span == null) {
                return new Result(null, null, I18n.t("Keine Uhrzeit erkannt", "No time recognized"));
            }
        }
        int start = span.start;
        int end = span.end;
        if (span.minutes < 0) {
            // Day and time of day right before or after the time belong to it
            for (Matcher m = BEFORE.matcher(rest.substring(0, start)); m.find();
                    m = BEFORE.matcher(rest.substring(0, start))) {
                dayOffset = applyWord(m.group(1), dayOffset, daytime);
                start = m.start();
            }
            for (Matcher m = AFTER.matcher(rest.substring(end)); m.find(); m = AFTER.matcher(rest.substring(end))) {
                dayOffset = applyWord(m.group(1), dayOffset, daytime);
                end += m.end();
            }
        }
        String message = clean(rest.substring(0, start) + " " + rest.substring(end));
        if (message.isEmpty() && alarm != null) {
            message = Character.toUpperCase(alarm.charAt(0)) + alarm.substring(1).toLowerCase(Locale.GERMAN);
        }
        if (message.isEmpty() && !allowEmptyText) {
            return new Result(null, null, I18n.t("Kein Text für die Erinnerung", "No text for the reminder"));
        }
        LocalDateTime when = span.minutes >= 0 ? now.plusMinutes(span.minutes) : resolve(span, dayOffset, daytime, now);
        if (when == null && weekRoll) {
            when = resolve(span, 7, daytime, now);
        }
        if (when == null) {
            return new Result(null, null, I18n.t("Zeit liegt in der Vergangenheit", "Time is in the past"));
        }
        return new Result(when, message, null);
    }

    public static String describe(LocalDateTime when, LocalDateTime now) {
        String time = when.format(DateTimeFormatter.ofPattern("HH:mm", Locale.GERMAN));
        LocalDate today = now.toLocalDate();
        LocalDate day = when.toLocalDate();
        if (day.equals(today)) {
            return time;
        }
        if (day.equals(today.plusDays(1))) {
            return I18n.t("morgen ", "tomorrow ") + time;
        }
        boolean year = day.getYear() != today.getYear();
        if (I18n.de()) {
            return DAY_NAMES_DE[day.getDayOfWeek().getValue() - 1] + " "
                    + when.format(DateTimeFormatter.ofPattern(year ? "dd.MM.yy " : "dd.MM. ", Locale.GERMAN)) + time;
        }
        return when.format(DateTimeFormatter.ofPattern(year ? "EEE MMM d yyyy, " : "EEE MMM d, ", Locale.ENGLISH)) + time;
    }

    private static final class Day {
        int start;
        int end;
        LocalDate date;
        String replacement = " ";
        boolean weekRoll;  // meant today but already past: one week later
        String error;
    }

    /** Weekday or date; the first if there are several. null if none. */
    private static Day findDay(String s, LocalDate today) {
        Day best = null;
        for (Day d : new Day[] {weekday(s, today), dayMonth(s, today), monthDay(s, today), numbers(s, today),
                wordDate(s, today), monthWordDay(s, today)}) {
            if (d != null && (best == null || d.start < best.start)) {
                best = d;
            }
        }
        return best;
    }

    private static Day weekday(String s, LocalDate today) {
        Matcher m = WEEKDAY.matcher(s);
        if (!m.find()) {
            return null;
        }
        Day d = new Day();
        d.start = m.start();
        d.end = m.end();
        String prefix = m.group(1) == null ? "" : m.group(1).toLowerCase(Locale.GERMAN);
        if (m.group(3) != null || prefix.startsWith("jede") || prefix.equals("every")) {
            d.error = I18n.t("Keine Wiederholungen", "No repeating reminders");
            return d;
        }
        int target = dayOfWeek(m.group(2).toLowerCase(Locale.GERMAN)).getValue();
        int offset = (target - today.getDayOfWeek().getValue() + 7) % 7;
        boolean strict = prefix.startsWith("nächst") || prefix.startsWith("naechst") || prefix.equals("next");
        if (offset == 0 && strict) {
            offset = 7;
        }
        d.weekRoll = offset == 0;
        d.date = today.plusDays(offset);
        String part = m.group(4) != null ? m.group(4) : m.group(5);
        if (part != null) {
            d.replacement = " " + daytimeAdverb(part.toLowerCase(Locale.GERMAN)) + " ";
        }
        return d;
    }

    private static DayOfWeek dayOfWeek(String name) {
        switch (name) {
            case "montag": case "monday": return DayOfWeek.MONDAY;
            case "dienstag": case "tuesday": return DayOfWeek.TUESDAY;
            case "mittwoch": case "wednesday": return DayOfWeek.WEDNESDAY;
            case "donnerstag": case "thursday": return DayOfWeek.THURSDAY;
            case "freitag": case "friday": return DayOfWeek.FRIDAY;
            case "samstag": case "sonnabend": case "saturday": return DayOfWeek.SATURDAY;
            default: return DayOfWeek.SUNDAY;
        }
    }

    private static String daytimeAdverb(String part) {
        switch (part) {
            case "morgen": case "früh": case "frueh": return "morgens";
            case "vormittag": return "vormittags";
            case "mittag": return "mittags";
            case "nachmittag": return "nachmittags";
            case "abend": return "abends";
            default: return "nachts";
        }
    }

    private static Day dayMonth(String s, LocalDate today) {
        Matcher m = DATE_DAY_MONTH.matcher(s);
        return m.find() ? date(m, today, Integer.parseInt(m.group(1)), month(m.group(2)), m.group(3)) : null;
    }

    private static Day wordDate(String s, LocalDate today) {
        Matcher m = WORD_DATE.matcher(s);
        for (int from = 0; from < s.length() && m.find(from); from = m.start() + 1) {
            int day = ordinal(m.group(2));
            if (day < 1 || day > 31) {
                continue;
            }
            int month = 0;
            if (MONTH_NAME.matcher(m.group(3)).matches()) {
                month = month(m.group(3));
            } else if (m.group(1) != null && !m.group(1).equalsIgnoreCase("on")) {
                // "am dritten fuenften": month as a number only with "am" before it, otherwise too many false hits
                month = ordinal(m.group(3));
            }
            if (month >= 1 && month <= 12) {
                return date(m, today, day, month, m.group(4));
            }
        }
        return null;
    }

    private static Day monthWordDay(String s, LocalDate today) {
        Matcher m = MONTH_WORD_DAY.matcher(s);
        while (m.find()) {
            int day = ordinal(m.group(2));
            if (day >= 1 && day <= 31) {
                return date(m, today, day, month(m.group(1)), m.group(3));
            }
        }
        return null;
    }

    /** "dritten", "dreissigsten", "first", "thirtieth", "twenty-first"; otherwise -1. */
    static int ordinal(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        Integer known = ORDINALS.get(w);
        if (known != null) {
            return known;
        }
        int dash = w.indexOf('-');
        if (dash > 0) {
            int tens = number(w.substring(0, dash));
            int ones = ordinal(w.substring(dash + 1));
            return tens % 10 == 0 && tens >= 20 && ones >= 1 && ones <= 9 ? tens + ones : -1;
        }
        if (w.endsWith("ieth")) {
            return number(w.substring(0, w.length() - 4) + "y");
        }
        if (w.endsWith("th")) {
            int n = number(w.substring(0, w.length() - 2));
            if (n > 0) {
                return n;
            }
        }
        Matcher m = ORDINAL_DE.matcher(w);
        if (!m.matches()) {
            return -1;
        }
        String base = m.group(1);
        known = ORDINALS.get(base);
        if (known != null) {
            return known;
        }
        int n = number(base);
        // "sechsten": the s belongs to the number, not to the ending
        return n > 0 ? n : m.group(2).startsWith("s") ? number(base + "s") : -1;
    }

    private static Day monthDay(String s, LocalDate today) {
        Matcher m = DATE_MONTH_DAY.matcher(s);
        return m.find() ? date(m, today, Integer.parseInt(m.group(2)), month(m.group(1)), m.group(3)) : null;
    }

    private static Day numbers(String s, LocalDate today) {
        Matcher m = DATE_NUMBERS.matcher(s);
        return m.find() ? date(m, today, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3)) : null;
    }

    /** Without a year the next such date from today. */
    private static Day date(Matcher m, LocalDate today, int day, int month, String yearText) {
        Day d = new Day();
        d.start = m.start();
        d.end = m.end();
        try {
            if (yearText != null) {
                int year = Integer.parseInt(yearText);
                d.date = LocalDate.of(yearText.length() == 2 ? 2000 + year : year, month, day);
            } else {
                d.date = LocalDate.of(today.getYear(), month, day);
                if (d.date.isBefore(today)) {
                    d.date = LocalDate.of(today.getYear() + 1, month, day);
                }
            }
        } catch (DateTimeException e) {
            d.error = I18n.t("Datum gibt es nicht", "No such date");
        }
        return d;
    }

    private static int month(String name) {
        String n = name.toLowerCase(Locale.GERMAN);
        String[][] months = {{"jan", "jän", "jae"}, {"feb"}, {"mär", "mae", "mar"}, {"apr"}, {"mai", "may"},
            {"jun"}, {"jul"}, {"aug"}, {"sep"}, {"okt", "oct"}, {"nov"}, {"dez", "dec"}};
        for (int i = 0; i < months.length; i++) {
            for (String prefix : months[i]) {
                if (n.startsWith(prefix)) {
                    return i + 1;
                }
            }
        }
        return 0;
    }

    private static final class Daytime {
        boolean am;
        boolean pm;
        boolean noon;
        boolean night;
    }

    private static Integer applyWord(String word, Integer dayOffset, Daytime d) {
        String w = word.toLowerCase(Locale.GERMAN).replaceAll("\\s+", " ");
        switch (w) {
            case "heute":
            case "today":
                return 0;
            case "morgen":
            case "tomorrow":
                return 1;
            case "übermorgen":
            case "uebermorgen":
                return 2;
            case "tonight":
                d.pm = true;
                return 0;
            case "the day after tomorrow":
                return 2;
            case "morgens":
            case "früh":
            case "frueh":
            case "vormittag":
            case "vormittags":
            case "morning":
            case "in the morning":
            case "this morning":
                d.am = true;
                break;
            case "mittag":
            case "mittags":
            case "noon":
            case "at noon":
                d.noon = true;
                break;
            case "nacht":
            case "nachts":
            case "night":
            case "at night":
                d.night = true;
                break;
            default:
                d.pm = true;
                break;
        }
        return dayOffset;
    }

    private static LocalDateTime resolve(Span span, Integer dayOffset, Daytime d, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (span.endOfDay) {
            return today.plusDays(dayOffset == null ? 1 : dayOffset + 1).atTime(0, span.minute);
        }
        int h = span.hour;
        boolean fixed = span.fixed;
        if (h <= 12 && !fixed) {
            if (d.am) {
                h = h == 12 ? 0 : h;
                fixed = true;
            } else if (d.pm) {
                h = h == 12 ? 12 : h + 12;
                fixed = true;
            } else if (d.noon) {
                h = h <= 4 ? h + 12 : h;
                fixed = true;
            } else if (d.night) {
                h = h == 12 ? 0 : h >= 8 ? h + 12 : h;
                fixed = true;
            }
        }
        if (dayOffset != null && dayOffset > 0) {
            return today.plusDays(dayOffset).atTime(h, span.minute);
        }
        LocalDateTime first = today.atTime(h, span.minute);
        if (first.isAfter(now)) {
            return first;
        }
        if (!fixed && h < 12) {  // "um 12 Uhr" means noon, not midnight
            LocalDateTime second = today.atTime(h + 12, span.minute);
            if (second.isAfter(now)) {
                return second;
            }
        }
        return dayOffset == null ? first.plusDays(1) : null;
    }

    private static Span defaultTime(String s, boolean dayGiven) {
        Matcher m = DAYPART.matcher(s);
        if (m.find()) {
            String w = m.group(1).toLowerCase(Locale.GERMAN);
            int hour = w.startsWith("vormittag") ? 10
                    : w.startsWith("nachmittag") || w.contains("afternoon") ? 15
                    : w.startsWith("mittag") || w.contains("noon") ? 12
                    : w.contains("abend") || w.contains("evening") ? 19
                    : w.contains("nacht") || w.contains("night") ? 22 : 8;
            return new Span(m.start(), m.end(), -1, hour, 0, true, false);
        }
        m = DAY_ONLY.matcher(s);
        if (m.find()) {
            int hour = m.group(1).equalsIgnoreCase("tonight") ? 19 : DAY_DEFAULT_HOUR;
            return new Span(m.start(), m.start(), -1, hour, 0, true, false);
        }
        return dayGiven ? new Span(0, 0, -1, DAY_DEFAULT_HOUR, 0, true, false) : null;
    }

    /** The first time phrase; the longest if they start at the same place. */
    private static Span findTime(String s) {
        Span best = null;
        for (Span candidate : new Span[] {fixedDuration(s), duration(s), half(s), relative(s), digital(s),
                withUhr(s), amPm(s), plain(s)}) {
            if (candidate != null && (best == null || candidate.start < best.start
                    || (candidate.start == best.start && candidate.end > best.end))) {
                best = candidate;
            }
        }
        return best;
    }

    private static Span fixedDuration(String s) {
        Matcher m = FIXED_DURATION.matcher(s);
        if (!m.find()) {
            return null;
        }
        String all = m.group().toLowerCase(Locale.GERMAN);
        long minutes = m.group(2) != null || all.contains("and a half") ? 90 : m.group(3) != null ? 15
                : m.group(4) != null ? 5 : 30;
        return new Span(m.start(), m.end(), minutes, 0, 0, true, false);
    }

    private static Span duration(String s) {
        Matcher m = DURATION.matcher(s);
        while (m.find()) {
            int amount = amount(m.group(1));
            if (amount < 0) {
                continue;
            }
            long minutes = amount * unitMinutes(m.group(2));
            int end = m.end();
            if (m.group(3) != null) {
                int extra = amount(m.group(3));
                if (extra >= 0) {
                    minutes += extra;
                } else {
                    end = m.end(2);
                }
            }
            if (minutes > 0) {
                return new Span(m.start(), end, minutes, 0, 0, true, false);
            }
        }
        return null;
    }

    private static long unitMinutes(String unit) {
        char c = unit.toLowerCase(Locale.GERMAN).charAt(0);
        return c == 'm' ? 1 : c == 't' || c == 'd' ? 24 * 60 : 60;
    }

    private static Span half(String s) {
        Matcher m = HALF.matcher(s);
        while (m.find()) {
            String kind = m.group(1).toLowerCase(Locale.GERMAN);
            int n = number(m.group(2));
            if (n >= 1 && n <= 24) {
                if (kind.equals("half")) {
                    return clock(m.start(), m.end(), n, 30, n > 12);
                }
                int h = n == 1 ? 12 : n - 1;
                int minute = kind.equals("halb") ? 30 : kind.equals("viertel") ? 15 : 45;
                return clock(m.start(), m.end(), h, minute, h > 12);
            }
        }
        return null;
    }

    private static Span relative(String s) {
        Matcher m = RELATIVE.matcher(s);
        while (m.find()) {
            String amount = m.group(2).toLowerCase(Locale.GERMAN);
            String direction = m.group(3).toLowerCase(Locale.GERMAN);
            boolean named = amount.equals("viertel") || amount.equals("quarter") || amount.equals("half");
            int minutes = amount.equals("half") ? 30 : named ? 15 : number(amount);
            int hour = number(m.group(4));
            boolean past = direction.equals("nach") || direction.equals("past") || direction.equals("after");
            // Without "um"/"at" only "viertel ...", otherwise it may be the message
            if (minutes < 0 || minutes >= 60 || hour < 0 || hour > 24 || (m.group(1) == null && !named)
                    || (amount.equals("half") && !past)) {
                continue;
            }
            int total = hour * 60 + (past ? minutes : -minutes);
            total = (total + 24 * 60) % (24 * 60);
            int h = total / 60;
            return clock(m.start(), m.end(), h == 0 && hour != 0 && hour != 24 ? 12 : h, total % 60, h > 12);
        }
        return null;
    }

    private static Span digital(String s) {
        Matcher m = DIGITAL.matcher(s);
        while (m.find()) {
            int h = Integer.parseInt(m.group(1));
            int minute = Integer.parseInt(m.group(2));
            if (h > 24 || minute > 59) {
                continue;
            }
            if (m.group(3) != null) {
                h = amPm(h, m.group(3));
                if (h < 0) {
                    continue;
                }
                return clock(m.start(), m.end(), h, minute, true);
            }
            return clock(m.start(), m.end(), h, minute, h > 12 || h == 0 || m.group(1).length() == 2 && m.group(1).startsWith("0"));
        }
        return null;
    }

    private static Span withUhr(String s) {
        Matcher m = WITH_UHR.matcher(s);
        while (m.find()) {
            int h = number(m.group(1));
            if (h < 0 || h > 24) {
                continue;
            }
            int minute = 0;
            int end = CommandHandler.lower(s).indexOf("uhr", m.end(1)) + 3;
            // Minutes only if it is surely not a quantity: "18 Uhr 30", not "18 Uhr 2 Brote kaufen"
            if (m.group(2) != null) {
                int value = number(m.group(2));
                if (value >= 10 && value <= 59 || (value >= 0 && value < 10 && m.group(2).length() == 2)) {
                    minute = value;
                    end = m.end(2);
                }
            }
            return clock(m.start(), end, h, minute, h > 12 || h == 0);
        }
        return null;
    }

    private static Span amPm(String s) {
        Matcher m = AM_PM.matcher(s);
        while (m.find()) {
            String marker = m.group(3).toLowerCase(Locale.GERMAN);
            // Without "at", "6 am ..." is German ("um 6 am Bahnhof")
            if (marker.equals("am") && m.group(1) == null) {
                continue;
            }
            int h = amPm(number(m.group(2)), marker);
            if (h >= 0) {
                return clock(m.start(), m.end(), h, 0, true);
            }
        }
        return null;
    }

    private static int amPm(int hour, String marker) {
        if (hour < 1 || hour > 12) {
            return -1;
        }
        boolean pm = marker.toLowerCase(Locale.GERMAN).startsWith("p");
        return pm ? (hour == 12 ? 12 : hour + 12) : (hour == 12 ? 0 : hour);
    }

    private static Span plain(String s) {
        Matcher m = PLAIN.matcher(s);
        while (m.find()) {
            String word = m.group(1).toLowerCase(Locale.GERMAN);
            int h = ARTICLES.contains(word) ? -1 : number(word);  // "um eine Pizza zu holen"
            if (h >= 0 && h <= 24) {
                return clock(m.start(), m.end(), h, 0, h > 12 || h == 0);
            }
        }
        return null;
    }

    private static Span clock(int start, int end, int hour, int minute, boolean fixed) {
        return new Span(start, end, -1, hour == 24 ? 0 : hour, minute, fixed, hour == 24);
    }

    static int number(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        if (w.matches("\\d{1,3}")) {
            return Integer.parseInt(w);
        }
        Integer n = NUMBERS.get(w);
        if (n != null) {
            return n;
        }
        Matcher m = COMPOUND.matcher(w);
        if (m.matches()) {
            int ones = m.group(1).equals("ein") ? 1 : NUMBERS.get(m.group(1));
            return NUMBERS.get(m.group(2)) + ones;
        }
        return -1;
    }

    private static int amount(String word) {
        return ARTICLES.contains(word.toLowerCase(Locale.GERMAN)) ? 1 : number(word);
    }

    static String clean(String raw) {
        String s = raw.trim().replaceAll("\\s+", " ").replaceAll(" ([,:;.!?])", "$1");
        boolean subordinate = false;
        String before;
        do {
            before = s;
            s = s.replaceFirst("^[\\s,:;.!?-]+", "")
                 .replaceFirst("(?iu)^(daran|ans|an(?:\\s+(?:den|die|das|dem))?|about|of|to|that|für|for|bitte|please)"
                         + E + "[\\s,:]*", "");
            Matcher dass = Pattern.compile("(?iu)^(dass|das)" + E + "\\s+(\\S+)").matcher(s);
            if (dass.find() && (dass.group(1).equalsIgnoreCase("dass")
                    || CommandHandler.PRONOUNS.contains(dass.group(2).toLowerCase(Locale.GERMAN)))) {
                s = s.substring(dass.end(1)).trim();
                subordinate = true;
            }
        } while (!s.equals(before));
        s = s.replaceFirst("[\\s,:;.!-]+$", "");
        if (subordinate) {
            s = CommandHandler.verbSecond(s).replaceFirst("[.!]+$", "");
        } else {
            Matcher zu = Pattern.compile("(?iu)^(?:(?:die|den|das|der|dem)\\s+)?(.*\\S)\\s+zu\\s+(\\S+)$").matcher(s);
            if (zu.matches()) {
                s = zu.group(1) + " " + zu.group(2);
            }
            s = INFINITIVE_ZU.matcher(s).replaceFirst("$1$2$3");
        }
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
