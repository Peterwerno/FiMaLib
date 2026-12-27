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
package org.fimalib.imports;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Command line of the import, see README.md.
 */
public final class Main {

    private static final String FINANZAGENTUR =
            "https://www.deutsche-finanzagentur.de/fileadmin/user_upload/Institutionelle-investoren/";

    /**
     * A command with the files it imports if none is given.
     *
     * @param addresses the addresses for the first day to import
     * @param daily true if the addresses depend on the day
     */
    private record Command(Source source, Function<LocalDate, List<String>> addresses, boolean daily) {

        Command(Source source, String address) {
            this(source, from -> List.of(address), false);
        }
    }

    private static final Map<String, Command> COMMANDS = Map.ofEntries(
            Map.entry("bunds", new Command(new BundList(), FINANZAGENTUR + "berichtswesen/einzelaufstellung_dt.xlsx")),
            Map.entry("bunds-history",
                    new Command(new BundList(), FINANZAGENTUR + "berichtswesen/einzelaufstellung_jahre_dt.xlsx")),
            Map.entry("bund-auctions",
                    new Command(new BundAuctions(), FINANZAGENTUR + "auktionen/emissionsergebnisse_aktuell_dt.xlsx")),
            Map.entry("bund-auctions-history",
                    new Command(new BundAuctions(), FINANZAGENTUR + "auktionen/emissionshistorie_dt.xlsx")),
            Map.entry("bund-prices", new Command(new BundPrices(), FINANZAGENTUR + "bundesbank/Rendite.pdf")),
            Map.entry("bund-index", new Command(new BundIndex(), from -> List.of(
                    FINANZAGENTUR + "indexverhaeltnis/archiv_referenzindex_bj2015_en.xlsx",
                    FINANZAGENTUR + "indexverhaeltnis/archiv_referenzindex_bj2025_en.xlsx"), false)),
            Map.entry("bund-curve", new Command(new BundCurve(), BundCurve::addresses, true)),
            Map.entry("ecb-curves", new Command(new EcbCurves(), EcbCurves::addresses, true)),
            Map.entry("us-curve", new Command(new TreasuryCurve(), TreasuryCurve::addresses, true)),
            Map.entry("indicators", new Command(new WorldBankIndicators(), from -> WorldBankIndicators.addresses(), false)),
            Map.entry("eurostat", new Command(new EurostatIndicators(), from -> EurostatIndicators.ADDRESSES, false)),
            Map.entry("historydb", new Command(new HistoryDb(), from -> List.of(), false)),
            Map.entry("exchange-lists", new Command(new ExchangeLists(), from -> List.of(), false)),
            Map.entry("shares", new Command(new Shares(), from -> List.of(), false)));

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(30)).build();

    private Main() {
    }

    public static void main(String[] args) throws IOException, InterruptedException, SQLException {
        boolean treasury = args.length > 0 && args[0].equals("us-auctions");
        if (args.length < 1 || args.length > 2 || !treasury && !COMMANDS.containsKey(args[0])
                || List.of("shares", "historydb").contains(args[0]) && args.length < 2) {
            System.err.println("""
                    Usage: Main <command> [file, address or date]
                      bunds                  outstanding German government securities
                      bunds-history          the same for each year since 1995
                      bund-auctions          German auctions of the current year
                      bund-auctions-history  German auctions since 1999
                      bund-prices            daily prices of the Bundesbank
                      bund-index             price index of the German inflation linked bonds
                      us-auctions [date]     US auctions from a date on, default: the last 60 days
                      bund-curve [date]      German zero curve of the Bundesbank, dates as above
                      ecb-curves [date]      euro area zero curves of the ECB
                      us-curve [date]        US Treasury par curve, always whole years
                      indicators             GDP, inflation and other indicators of all countries, World Bank
                      eurostat               government debt and monthly inflation of European countries
                      shares <file>          own list, prices or events of shares, indices and futures
                      historydb <file>       historical prices of the Berlin exchange, dump of historydb without tblusers
                      exchange-lists <file>  historical prices read from scans, after historydb
                    Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD, FIMALIB_ARCHIVE (optional),
                      FIMALIB_USER_ID (your number in tblUsers, only for a file or address of your own)""");
            System.exit(2);
        }
        String archive = System.getenv("FIMALIB_ARCHIVE");
        try (Database database = new Database(DriverManager.getConnection(environment("FIMALIB_DB_URL"),
                environment("FIMALIB_DB_USER"), environment("FIMALIB_DB_PASSWORD")))) {
            Command command = COMMANDS.get(args[0]);
            String file = !treasury && args.length > 1 && !isDate(command, args[1]) ? args[1] : null;
            // A person has chosen this file, so somebody else has to approve its values.
            Long person = file == null ? null : Long.valueOf(environment("FIMALIB_USER_ID"));
            Import imports = new Import(database, archive == null ? null : Path.of(archive), person);
            if (treasury) {
                LocalDate from = args.length > 1 ? LocalDate.parse(args[1]) : LocalDate.now().minusDays(60);
                importTreasury(imports, from);
            } else {
                boolean failed = false;
                for (String origin : origins(command, args.length > 1 ? args[1] : null)) {
                    try {
                        System.out.println(origin + ": " + imports.run(command.source(), origin, read(origin)));
                    } catch (IOException e) {
                        // The other files do not depend on this one.
                        System.err.println(origin + ": " + e.getMessage());
                        failed = true;
                    }
                }
                if (failed) {
                    System.exit(1);
                }
            }
        }
    }

    private static boolean isDate(Command command, String argument) {
        return command.daily() && argument.matches("\\d{4}-\\d{2}-\\d{2}");
    }

    private static List<String> origins(Command command, String argument) {
        if (argument != null && !isDate(command, argument)) {
            return List.of(argument);
        }
        return command.addresses().apply(argument == null ? LocalDate.now().minusDays(60) : LocalDate.parse(argument));
    }

    private static void importTreasury(Import imports, LocalDate from)
            throws IOException, InterruptedException, SQLException {
        int pages = 1;
        for (int page = 1; page <= pages; page++) {
            String address = TreasuryAuctions.ADDRESS + "?filter=comp_auction_close_date:gte:" + from
                    + "&sort=comp_auction_close_date,cusip&page%5Bsize%5D=5000&page%5Bnumber%5D=" + page
                    + "&fields=" + TreasuryAuctions.FIELDS;
            byte[] file = read(address);
            pages = TreasuryAuctions.pages(file);
            System.out.println("US auctions from " + from + ", page " + page + " of " + pages + ": "
                    + imports.run(new TreasuryAuctions(), address, file));
        }
    }

    private static byte[] read(String origin) throws IOException, InterruptedException {
        if (!origin.startsWith("https://")) {
            return Files.readAllBytes(Path.of(origin));
        }
        HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder(URI.create(origin))
                .timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException(origin + ": HTTP status " + response.statusCode());
        }
        return response.body();
    }

    private static String environment(String name) {
        String value = System.getenv(name);
        if (value == null) {
            throw new IllegalArgumentException("The environment variable " + name + " is not set");
        }
        return value;
    }
}
