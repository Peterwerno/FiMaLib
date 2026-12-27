/*
 * Copyright (C) 2026 Peter Werno.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301  USA
 */
package org.fimalib.review;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Shows imported values and approves them from the command line, see README.md.
 * 
 * @author Peter Werno
 */
public final class Main {
    private static final String USAGE = """
            Usage: Main <command>
              overview [selection]                                       number of values by quality
              list <selection>                                           the same for each time series and curve
              flagged <selection> [from] [to]                            conspicuous values without a decision
              show <selection> [from] [to]                               all values of one time series or curve
              approve <selection> <state> [from] [to] [comment]          silver to gold, without conspicuous values
              approve-flagged <selection> <state> <from> <to> <comment>  only conspicuous values
              suspect <selection> <from> <to> <comment>                  do not use until this is clarified
              reject <selection> <from> <to> <comment>                   wrong, do not use
              reset <selection> <from> <to> <comment>                    back to silver
            <selection>: all, source:5, indicator:GDP_USD, indicator:GDP_USD/DE, series:12 or curve:7
            <state>: the time that overview, list, flagged and show print
            Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD, FIMALIB_USER_ID""";
    private static final List<String> LEVELS = List.of("rejected", "suspicious", "silver", "gold");

    /** Numbers of values. */
    private static final class Counts {
        private int total;
        private int gold;
        private int open;
        private int flagged;
        private int blocked;

        void add(ReviewObject object, List<Entry> entries, long userId) {
            for (Entry entry : entries) {
                if (entry.withdrawn()) continue;
                this.total++;
                if (entry.quality() == Entry.GOLD) this.gold++;
                else if (!entry.allowsApprovalBy(userId, object)) this.blocked++;
                else if (entry.open()) this.open++;
                else this.flagged++;
            }
        }

        @Override
        public String toString() {
            return this.total + "\t" + this.gold + "\t" + this.open + "\t" + this.flagged + "\t" + this.blocked;
        }
    }

    private Main() {
    }

    public static void main(String[] args) throws SQLException {
        if (args.length == 0) {
            System.err.println(USAGE);
            System.exit(2);
        }
        try (Connection connection = DriverManager.getConnection(environment("FIMALIB_DB_URL"), environment("FIMALIB_DB_USER"),
                environment("FIMALIB_DB_PASSWORD"))) {
            connection.setAutoCommit(false);
            try {
                System.out.println(run(connection, Long.parseLong(environment("FIMALIB_USER_ID")), args));
                connection.commit();
            }
            catch (ReviewException ex) {
                connection.rollback();
                System.err.println(ex.getMessage());
                System.exit(1);
            }
        }
    }

    /**
     * Executes a command without committing it.
     * 
     * @return the text for the user
     */
    static String run(Connection connection, long userId, String... args) throws SQLException {
        String command = args[0];
        int least = switch (command) {
            case "overview" -> 1;
            case "list", "flagged", "show" -> 2;
            case "approve" -> 3;
            case "suspect", "reject", "reset" -> 5;
            case "approve-flagged" -> 6;
            default -> Integer.MAX_VALUE;
        };
        int most = switch (command) {
            case "overview", "list" -> 2;
            case "flagged", "show" -> 4;
            case "approve" -> 6;
            default -> least;
        };
        if (args.length < least || args.length > most) throw new ReviewException(USAGE);

        ReviewStore store = new ReviewStore(connection, userId);
        Selection selection = args.length == 1 ? Selection.ALL : Selection.parse(args[1]);
        // Taken before reading, so that it never covers a value that is not shown
        String state = "\nState: " + ReviewStore.now();
        return switch (command) {
            case "overview" -> table(store, userId, selection, "selection\tname\tsource", Main::group) + state;
            case "list" -> table(store, userId, selection, "selection\tname\tsource\tfrequency",
                    object -> object.key() + "\t" + object.name() + "\t" + object.source() + "\t" + object.frequency()) + state;
            case "flagged" -> flagged(store, selection, date(args, 2), date(args, 3)) + state;
            case "show" -> show(store, selection, date(args, 2), date(args, 3)) + state;
            case "approve" -> format("approved", store.approve(selection, time(args[2]), date(args, 3), date(args, 4), args.length > 5 ? args[5] : null));
            case "approve-flagged" -> format("approved", store.approveFlagged(selection, time(args[2]), date(args, 3), date(args, 4), args[5]));
            case "suspect" -> format("marked as suspicious", store.suspect(selection, date(args, 2), date(args, 3), args[4]));
            case "reject" -> format("rejected", store.reject(selection, date(args, 2), date(args, 3), args[4]));
            default -> format("reset to silver", store.reset(selection, date(args, 2), date(args, 3), args[4]));
        };
    }

    /** One line for each indicator, each curve and the prices of each source. */
    private static String group(ReviewObject object) {
        if (object.curve()) return object.key() + "\t" + object.name() + "\t" + object.source();
        if (object.indicator() != null) return "indicator:" + object.indicator() + "\t" + object.frequency() + "\t" + object.source();

        return "source:" + object.sourceId() + "\t" + object.measure() + "\t" + object.source();
    }

    private static String table(ReviewStore store, long userId, Selection selection, String heading, Function<ReviewObject, String> group)
            throws SQLException {
        Map<String, Counts> counts = new LinkedHashMap<>();
        store.read(selection, (object, entries) -> counts.computeIfAbsent(group.apply(object), key -> new Counts()).add(object, entries, userId));

        return heading + "\tvalues\tgold\topen\tflagged\tblocked\n"
                + counts.entrySet().stream().map(entry -> entry.getKey() + "\t" + entry.getValue()).collect(Collectors.joining("\n"));
    }

    private static String flagged(ReviewStore store, Selection selection, LocalDate from, LocalDate to) throws SQLException {
        List<String> rows = new ArrayList<>(List.of("selection\tname\tdate\tvalue\tsource\tquality\tfinding"));
        store.read(selection, (object, entries) -> entries.stream().filter(entry -> entry.flagged() && inPeriod(entry, from, to))
                .forEach(entry -> rows.add(String.join("\t", object.key(), object.name(), entry.date().toString(), format(entry.values()),
                        object.source(), LEVELS.get(entry.quality()), entry.finding() == null ? "" : entry.finding()))));

        return String.join("\n", rows);
    }

    private static String show(ReviewStore store, Selection selection, LocalDate from, LocalDate to) throws SQLException {
        List<ReviewObject> objects = store.find(selection);
        if (objects.size() > 1) {
            throw new ReviewException(objects.size() + " time series and curves match, list shows their numbers");
        }
        List<String> rows = new ArrayList<>();
        store.read(selection, (object, entries) -> {
            rows.add(object.name() + ", " + object.unit());
            rows.add("date\tversion\tvalue\tsource\tstatus\tquality\tapproved before\trecorded\tby\treviewed by\tfinding");
            entries.stream().filter(entry -> inPeriod(entry, from, to)).forEach(entry -> rows.add(String.join("\t", entry.date().toString(),
                    String.valueOf(entry.version()), format(entry.values()), object.source(), entry.status(), entry.withdrawn() ? "" : LEVELS.get(entry.quality()),
                    entry.approved() == null ? "" : format(entry.approved()), entry.recorded().toString(), format(entry.recorder()), format(entry.decision()),
                    entry.finding() == null ? "" : entry.finding())));
        });

        return String.join("\n", rows);
    }

    private static boolean inPeriod(Entry entry, LocalDate from, LocalDate to) {
        return (from == null || !entry.date().isBefore(from)) && (to == null || !entry.date().isAfter(to));
    }

    private static String format(String action, ReviewStore.Result result) {
        StringBuilder text = new StringBuilder().append(result.done()).append(" values ").append(action);
        if (result.sole() > 0) text.append("\n").append(result.sole()).append(" of them without a second person, this is recorded");
        if (result.flagged() > 0) text.append("\n").append(result.flagged()).append(" left out, conspicuous: see flagged");
        if (result.own() > 0) text.append("\n").append(result.own()).append(" left out, you recorded them: another person has to decide");
        if (result.unknown() > 0) text.append("\n").append(result.unknown()).append(" left out, it is unknown who provided them");
        if (result.changed() > 0) text.append("\n").append(result.changed()).append(" left out, they are newer than the given state");

        return text.toString();
    }

    private static String format(Entry.Recorder recorder) {
        return recorder.automatic() ? "import" : recorder.userId() == null ? "unknown" : "user " + recorder.userId();
    }

    private static String format(Entry.Decision decision) {
        return decision == null ? "" : "user " + decision.userId() + (decision.sole() ? " alone" : "");
    }

    /** Formats a value, or the rates of a curve with their terms in years. */
    private static String format(SortedMap<Double, Double> values) {
        if (values.isEmpty()) return "";
        if (values.size() == 1 && values.firstKey() == 0.0) return Checks.format(values.get(0.0));

        return values.entrySet().stream().map(entry -> Checks.formatTerm(entry.getKey()) + "=" + Checks.format(entry.getValue()))
                .collect(Collectors.joining(" "));
    }

    private static LocalDate date(String[] args, int position) {
        try {
            return args.length > position ? LocalDate.parse(args[position]) : null;
        }
        catch (DateTimeException ex) {
            throw new ReviewException("Not a date: " + args[position], ex);
        }
    }

    private static LocalDateTime time(String text) {
        try {
            return LocalDateTime.parse(text);
        }
        catch (DateTimeException ex) {
            throw new ReviewException("Not a state, use the time that show, list or overview print: " + text, ex);
        }
    }

    private static String environment(String name) {
        String value = System.getenv(name);
        if (value == null) throw new IllegalArgumentException("The environment variable " + name + " is not set");
        return value;
    }
}
