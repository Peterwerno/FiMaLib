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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.fimalib.instrument.option.ExerciseStyle;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.PremiumStyle;

/**
 * Reads bookings or contracts from a CSV file. The heading decides what the
 * file contains, the columns can have any order. See README.md.
 * 
 * @author Peter Werno
 */
public final class BookingFile {
    private static final Set<String> BOOKING_COLUMNS = Set.of("date", "settlement", "kind", "instrument", "quantity", "price",
            "accrued", "fees", "amount", "currency", "reference", "comment");
    private static final Set<String> CONTRACT_COLUMNS = Set.of("name", "kind", "convention", "start", "end", "rate", "spread", "payfixed",
            "underlying", "type", "style", "premium", "strike", "expiry", "multiplier");
    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT);

    /**
     * @param added the number of new bookings or contracts
     * @param unchanged the number of those that existed already
     */
    public record Result(int added, int unchanged) {
    }

    private final List<String> heading;
    private final char separator;

    private BookingFile(List<String> heading, char separator) {
        this.heading = heading;
        this.separator = separator;
    }

    /**
     * Adds all bookings or contracts of a file to a portfolio. The caller has to
     * roll back the transaction if this fails, so that never only a part of a
     * file is booked.
     * 
     * @throws PortfolioException with all errors of the file
     */
    public static Result load(PortfolioStore store, long portfolioId, byte[] content) throws SQLException {
        String text = new String(content, StandardCharsets.UTF_8);
        List<String> lines = (text.startsWith("\uFEFF") ? text.substring(1) : text).lines().toList();
        if (lines.isEmpty()) throw new PortfolioException("The file is empty");

        char separator = lines.get(0).contains(";") ? ';' : ',';
        List<String> heading = split(lines.get(0), separator).stream().map(name -> name.strip().toLowerCase(Locale.ROOT)).toList();
        boolean contracts = heading.contains("name");
        Set<String> known = contracts ? CONTRACT_COLUMNS : BOOKING_COLUMNS;
        Set<String> required = contracts ? Set.of("name", "kind") : Set.of("date", "kind", "reference");
        if (!known.containsAll(heading) || !heading.containsAll(required) || new HashSet<>(heading).size() < heading.size()) {
            throw new PortfolioException("Unknown heading. Possible columns are " + String.join(", ", known.stream().sorted().toList())
                    + ", needed are " + String.join(", ", required.stream().sorted().toList()));
        }

        BookingFile file = new BookingFile(heading, separator);
        List<String> errors = new ArrayList<>();
        int added = 0;
        int unchanged = 0;
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            try {
                List<String> cells = split(lines.get(i), separator);
                if (cells.size() != heading.size()) {
                    throw new PortfolioException("The line has " + cells.size() + " columns, but the heading has " + heading.size());
                }
                if (contracts ? store.addContract(portfolioId, file.contract(store, cells)) : store.book(portfolioId, file.booking(cells))) added++;
                else unchanged++;
            }
            catch (PortfolioException ex) {
                errors.add("Line " + (i + 1) + ": " + ex.getMessage());
            }
        }
        if (!errors.isEmpty()) throw new PortfolioException(String.join("\n", errors));

        return new Result(added, unchanged);
    }

    private BookingRequest booking(List<String> cells) {
        return new BookingRequest(this.date(cells, "date"), this.date(cells, "settlement"),
                BookingKind.ofCode(String.valueOf(this.cell(cells, "kind")).toLowerCase(Locale.ROOT)), this.cell(cells, "instrument"),
                this.number(cells, "quantity"), this.number(cells, "price"), this.number(cells, "accrued"), this.number(cells, "fees"),
                this.number(cells, "amount"), this.cell(cells, "currency"), this.cell(cells, "reference"), this.cell(cells, "comment"));
    }

    private Contract contract(PortfolioStore store, List<String> cells) throws SQLException {
        InstrumentKind kind = switch (String.valueOf(this.cell(cells, "kind")).toLowerCase(Locale.ROOT)) {
            case "swap" -> InstrumentKind.SWAP;
            case "fra" -> InstrumentKind.FRA;
            case "floater" -> InstrumentKind.FLOATER;
            case "option" -> InstrumentKind.OPTION;
            case "cap" -> InstrumentKind.CAP;
            case "floor" -> InstrumentKind.FLOOR;
            case "swaption" -> InstrumentKind.SWAPTION;
            default -> throw new PortfolioException("The kind of a contract must be swap, fra, floater, option, cap, floor or swaption");
        };
        BigDecimal rate = this.number(cells, "rate");
        BigDecimal spread = this.number(cells, "spread");
        String payFixed = this.cell(cells, "payfixed");
        BigDecimal multiplier = this.number(cells, "multiplier");
        boolean fixed = kind == InstrumentKind.SWAP || kind == InstrumentKind.FRA;
        if (fixed && rate == null) throw new PortfolioException("The rate is missing");
        if ((fixed || kind == InstrumentKind.SWAPTION) != (payFixed != null) || payFixed != null && !payFixed.equals("true") && !payFixed.equals("false")) {
            throw new PortfolioException("payfixed must be true or false for swaps, FRAs and swaptions, and empty for all others");
        }

        return new Contract(this.cell(cells, "name"), kind, this.cell(cells, "convention"), this.date(cells, "start"), this.date(cells, "end"),
                rate == null ? 0 : rate.doubleValue(), spread == null ? 0 : spread.doubleValue(), "true".equals(payFixed), multiplier == null ? 0 : multiplier.doubleValue(), this.option(store, kind, cells));
    }

    private OptionTerms option(PortfolioStore store, InstrumentKind kind, List<String> cells) throws SQLException {
        BigDecimal strike = this.number(cells, "strike");
        LocalDate expiry = this.date(cells, "expiry");
        String underlying = this.cell(cells, "underlying");
        String type = this.cell(cells, "type");
        String style = this.cell(cells, "style");
        String premium = this.cell(cells, "premium");
        if (kind != InstrumentKind.OPTION) {
            if (underlying != null || type != null || style != null || premium != null || this.cell(cells, "multiplier") != null) {
                throw new PortfolioException("Only options have an underlying, type, style, premium and multiplier");
            }
            if (kind.isRateOption()) {
                if (strike == null) throw new PortfolioException("The strike is missing");
                return OptionTerms.onRate(strike.doubleValue(), expiry);
            }
            if (strike != null || expiry != null) throw new PortfolioException("Only options have a strike and an expiry");
            return null;
        }
        if (strike == null || expiry == null || underlying == null) throw new PortfolioException("The strike, expiry or underlying is missing");

        OptionTerms.Underlying found = store.findUnderlying(underlying);
        // Options on futures exist with both, and the wrong one would give a wrong value
        if (premium == null && found.kind() != OptionTerms.UnderlyingKind.FUTURE) premium = "upfront";
        return new OptionTerms(choice("type", type, OptionType.class), choice("style", style, ExerciseStyle.class),
                choice("premium", premium, PremiumStyle.class), found, strike.doubleValue(), expiry);
    }

    private static <T extends Enum<T>> T choice(String column, String text, Class<T> values) {
        for (T value : values.getEnumConstants()) {
            if (value.name().equalsIgnoreCase(text)) return value;
        }
        throw new PortfolioException("The " + column + " must be " + String.join(" or ", Arrays.stream(values.getEnumConstants())
                .map(value -> value.name().toLowerCase(Locale.ROOT)).toList()) + (text == null ? "" : ", but is " + text));
    }

    /** Returns a cell, or null if it is empty or the column is missing. */
    private String cell(List<String> cells, String name) {
        int column = this.heading.indexOf(name);
        String text = column < 0 ? "" : cells.get(column).strip();
        return text.isEmpty() ? null : text;
    }

    private LocalDate date(List<String> cells, String name) {
        String text = this.cell(cells, name);
        try {
            return text == null ? null : text.contains(".") ? LocalDate.parse(text, GERMAN_DATE) : LocalDate.parse(text);
        }
        catch (DateTimeException ex) {
            throw new PortfolioException("Not a date: " + text, ex);
        }
    }

    /** Files with semicolons come from German programs and have a decimal comma. */
    private BigDecimal number(List<String> cells, String name) {
        String text = this.cell(cells, name);
        if (text == null) return null;

        boolean german = this.separator == ';';
        if (!text.matches(german ? "-?(\\d+|\\d{1,3}(\\.\\d{3})+(?=,))(,\\d+)?" : "-?\\d+(\\.\\d+)?")) {
            throw new PortfolioException("Not a number" + (german ? " with a decimal comma: " : ": ") + text);
        }
        return new BigDecimal(german ? text.replace(".", "").replace(',', '.') : text);
    }

    private static List<String> split(String line, char separator) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (char c : line.toCharArray()) {
            if (c == '"') quoted = !quoted;
            else if (c == separator && !quoted) {
                cells.add(cell.toString());
                cell.setLength(0);
            }
            else cell.append(c);
        }
        cells.add(cell.toString());

        return cells;
    }
}
