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
package org.fimalib.portfolio;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Manages the portfolios of a user from the command line, see README.md.
 * 
 * @author Peter Werno
 */
public final class Main {
    private static final String USAGE = """
            Usage: Main <command>
              list                                           portfolios you may read
              create <name> <currency> [selection]           new portfolio of your own
              create-model <name> <currency> [selection]     the same for a model portfolio
              load <portfolio> <file>                        bookings or contracts from a CSV file
              reverse <portfolio> <reference> [comment]      cancel a booking
              positions <portfolio> [date]                   quantities and cash balances
              bookings <portfolio> [date]                    bookings up to a date
              access <portfolio>                             who may use your portfolio
              share <portfolio> user|group <number> read|write
              unshare <portfolio> user|group <number>
            <portfolio> is a name or a number.
            Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD, FIMALIB_USER_ID""";

    private Main() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length == 0) {
            System.err.println(USAGE);
            System.exit(2);
        }
        try (Connection connection = DriverManager.getConnection(environment("FIMALIB_DB_URL"), environment("FIMALIB_DB_USER"),
                environment("FIMALIB_DB_PASSWORD"))) {
            connection.setAutoCommit(false);
            try {
                System.out.println(run(new PortfolioStore(connection, Long.parseLong(environment("FIMALIB_USER_ID"))), args));
                connection.commit();
            }
            catch (PortfolioException ex) {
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
    static String run(PortfolioStore store, String... args) throws IOException, SQLException {
        String command = args[0];
        int most = switch (command) {
            case "list" -> 1;
            case "access" -> 2;
            case "load", "positions", "bookings" -> 3;
            case "create", "create-model", "reverse", "unshare" -> 4;
            case "share" -> 5;
            default -> 0;
        };
        int least = switch (command) {
            case "positions", "bookings" -> 2;
            case "create", "create-model", "reverse" -> 3;
            default -> most;
        };
        if (args.length > most || args.length < least) throw new PortfolioException(USAGE);

        if (command.equals("list")) {
            List<Portfolio> portfolios = store.list();
            return table("number\tname\tcurrency\tkind\taccess", portfolios.stream().map(portfolio -> portfolio.id() + "\t"
                    + portfolio.name() + "\t" + portfolio.currency() + "\t" + portfolio.kind() + "\t"
                    + (portfolio.owned() ? "owner" : portfolio.writable() ? "write" : "read")).toList());
        }
        if (command.startsWith("create")) {
            long id = store.create(args[1], command.equals("create") ? "real" : "model", args[2], args.length > 3 ? args[3] : null);
            return "Portfolio " + id + " created";
        }

        Portfolio portfolio = store.find(args[1]);
        switch (command) {
            case "load" -> {
                BookingFile.Result result = BookingFile.load(store, portfolio.id(), Files.readAllBytes(Path.of(args[2])));
                return result.added() + " added, " + result.unchanged() + " unchanged";
            }
            case "reverse" -> {
                store.reverse(portfolio.id(), args[2], args.length > 3 ? args[3] : null);
                return "Booking " + args[2] + " reversed";
            }
            case "positions" -> {
                LocalDate date = date(args);
                return format(Positions.of(store.readBookings(portfolio.id(), date, null), date));
            }
            case "bookings" -> {
                return table("date\tsettlement\tkind\tinstrument\tquantity\tprice\taccrued\tfees\tamount\tcurrency\treference\tcomment",
                        store.readBookings(portfolio.id(), date(args), null).stream().map(Main::format).toList());
            }
            case "access" -> {
                return table("holder\tnumber\taccess", store.listGrants(portfolio.id()).stream().map(grant ->
                        (grant.group() ? "group" : "user") + "\t" + grant.holderId() + "\t" + (grant.write() ? "write" : "read")).toList());
            }
            case "share" -> {
                store.grant(portfolio.id(), new Grant(choice(args[2], "group", "user"), number(args[3]), choice(args[4], "write", "read")));
                return portfolio.name() + " shared with " + args[2] + " " + args[3] + " (" + args[4] + ")";
            }
            default -> {
                store.revoke(portfolio.id(), choice(args[2], "group", "user"), number(args[3]));
                return portfolio.name() + " no longer shared with " + args[2] + " " + args[3];
            }
        }
    }

    private static String format(Positions positions) {
        StringBuilder text = new StringBuilder("instrument\tkind\tquantity\tcurrency\tpaid");
        positions.quantities().forEach((holding, quantity) -> text.append('\n').append(String.join("\t", holding.name(),
                holding.kind().name().toLowerCase(), plain(quantity), holding.currency(), "")));
        positions.cash().forEach((currency, balance) -> text.append('\n').append(String.join("\t", "Cash", "cash", plain(balance), currency,
                plain(positions.settledCash().get(currency)))));
        return text.toString();
    }

    private static String format(Booking booking) {
        return String.join("\t", Arrays.asList(booking.tradeDate().toString(), booking.settlementDate().toString(), booking.kind().getCode(),
                booking.holding().name(), plain(booking.quantity()), plain(booking.price()), plain(booking.accrued()), plain(booking.fees()),
                plain(booking.cashAmount()), booking.currency(), booking.reference(), booking.comment() == null ? "" : booking.comment()));
    }

    private static String table(String heading, List<String> rows) {
        return rows.isEmpty() ? heading : heading + "\n" + String.join("\n", rows);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static boolean choice(String text, String yes, String no) {
        if (!text.equals(yes) && !text.equals(no)) throw new PortfolioException("Expected " + no + " or " + yes + ", but found " + text);
        return text.equals(yes);
    }

    private static long number(String text) {
        if (!text.matches("\\d{1,18}")) throw new PortfolioException("Not a number: " + text);
        return Long.parseLong(text);
    }

    private static LocalDate date(String[] args) {
        try {
            return args.length > 2 ? LocalDate.parse(args[2]) : LocalDate.now();
        }
        catch (DateTimeException ex) {
            throw new PortfolioException("Not a date: " + args[2], ex);
        }
    }

    private static String environment(String name) {
        String value = System.getenv(name);
        if (value == null) throw new IllegalArgumentException("The environment variable " + name + " is not set");
        return value;
    }
}
