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
import java.util.Map;

/**
 * Command line of the import, see README.md.
 */
public final class Main {

    private static final String FINANZAGENTUR =
            "https://www.deutsche-finanzagentur.de/fileadmin/user_upload/Institutionelle-investoren/";

    /** A command with the file it imports if none is given. */
    private record Command(Source source, String address) {
    }

    private static final Map<String, Command> COMMANDS = Map.of(
            "bunds", new Command(new BundList(), FINANZAGENTUR + "berichtswesen/einzelaufstellung_dt.xlsx"),
            "bunds-history",
            new Command(new BundList(), FINANZAGENTUR + "berichtswesen/einzelaufstellung_jahre_dt.xlsx"),
            "bund-auctions",
            new Command(new BundAuctions(), FINANZAGENTUR + "auktionen/emissionsergebnisse_aktuell_dt.xlsx"),
            "bund-auctions-history",
            new Command(new BundAuctions(), FINANZAGENTUR + "auktionen/emissionshistorie_dt.xlsx"),
            "bund-prices", new Command(new BundPrices(), FINANZAGENTUR + "bundesbank/Rendite.pdf"));

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(30)).build();

    private Main() {
    }

    public static void main(String[] args) throws IOException, InterruptedException, SQLException {
        boolean treasury = args.length > 0 && args[0].equals("us-auctions");
        if (args.length < 1 || args.length > 2 || !treasury && !COMMANDS.containsKey(args[0])) {
            System.err.println("""
                    Usage: Main <command> [file or address]
                      bunds                  outstanding German government securities
                      bunds-history          the same for each year since 1995
                      bund-auctions          German auctions of the current year
                      bund-auctions-history  German auctions since 1999
                      bund-prices            daily prices of the Bundesbank
                      us-auctions [date]     US auctions from a date on, default: the last 60 days
                    Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD, FIMALIB_ARCHIVE (optional)""");
            System.exit(2);
        }
        String archive = System.getenv("FIMALIB_ARCHIVE");
        try (Database database = new Database(DriverManager.getConnection(environment("FIMALIB_DB_URL"),
                environment("FIMALIB_DB_USER"), environment("FIMALIB_DB_PASSWORD")))) {
            Import imports = new Import(database, archive == null ? null : Path.of(archive));
            if (treasury) {
                LocalDate from = args.length > 1 ? LocalDate.parse(args[1]) : LocalDate.now().minusDays(60);
                importTreasury(imports, from);
            } else {
                Command command = COMMANDS.get(args[0]);
                String origin = args.length > 1 ? args[1] : command.address();
                System.out.println(origin + ": " + imports.run(command.source(), origin, read(origin)));
            }
        }
    }

    private static void importTreasury(Import imports, LocalDate from)
            throws IOException, InterruptedException, SQLException {
        int pages = 1;
        for (int page = 1; page <= pages; page++) {
            String address = TreasuryAuctions.ADDRESS + "?filter=auction_date:gte:" + from
                    + "&sort=auction_date,cusip&page%5Bsize%5D=5000&page%5Bnumber%5D=" + page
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
