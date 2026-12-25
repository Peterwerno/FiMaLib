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
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Auctions of US Treasury bills, notes and bonds since November 1979 from the
 * Fiscal Data API. The securities are created from their first auction.
 */
class TreasuryAuctions implements Source {

    static final String ADDRESS = "https://api.fiscaldata.treasury.gov/services/api/fiscal_service"
            + "/v1/accounting/od/auctions_query";

    /** The fields to request. The API provides more than 100. */
    static final String FIELDS = "record_date,cusip,security_type,security_term,original_security_term,auction_date,"
            + "issue_date,maturity_date,dated_date,original_issue_date,original_dated_date,first_int_payment_date,"
            + "int_rate,int_payment_frequency,spread,floating_rate,inflation_index_security,cash_management_bill_cmb,"
            + "callable,call_date,called_date,reopening,series,high_price,low_price,price_per100,avg_med_price,"
            + "high_yield,high_discnt_rate,high_investment_rate,high_discnt_margin,total_accepted,total_tendered,"
            + "offering_amt,min_to_issue,ref_cpi_on_dated_date,index_ratio_on_issue_date,original_cusip,"
            + "announcemtd_cusip,corpus_cusip,first_int_period";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String name() {
        return "US Treasury auctions";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.TREASURY;
    }

    @Override
    public String format() {
        return "json";
    }

    @Override
    public List<String> split(byte[] file) throws IOException {
        JsonNode data = JSON.readTree(file).path("data");
        if (!data.isArray()) {
            throw new IOException("Unexpected answer of the Fiscal Data API: no data");
        }
        List<String> records = new ArrayList<>();
        for (JsonNode auction : data) {
            records.add(auction.toString());
        }
        return records;
    }

    /** Returns the number of pages of a query from one of its answers. */
    static int pages(byte[] file) throws IOException {
        JsonNode pages = JSON.readTree(file).path("meta").path("total-pages");
        if (!pages.isInt()) {
            throw new IOException("Unexpected answer of the Fiscal Data API: no number of pages");
        }
        return pages.intValue();
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {
            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                return convertAuction(new Auction(record.content()), record, store);
            }

            @Override
            public void finish() {
                // The structure was checked by split.
            }
        };
    }

    private static Outcome convertAuction(Auction auction, RawRecord record, Store store)
            throws ConversionException, SQLException {
        BigDecimal amount = auction.number("total_accepted");
        BigDecimal lowestPrice = auction.number("high_price"); // the price of the highest accepted yield
        if (amount == null || lowestPrice == null) {
            return Outcome.skipped("No result: not published yet or auction cancelled");
        }
        // Average of multiple-price auctions, otherwise all bidders pay the same price.
        BigDecimal price = auction.number("price_per100");
        if (price == null) {
            price = auction.number("avg_med_price");
        }
        if (price == null || price.signum() == 0) {
            price = lowestPrice;
        }
        BigDecimal yield = auction.percent("high_yield");
        if (yield == null) {
            yield = auction.percent("high_investment_rate");
        }
        Bond bond = createBond(auction);
        LocalDate auctionDate = auction.date("auction_date");
        LocalDate issueDate = auction.date("issue_date");
        BigDecimal bids = auction.number("total_tendered");
        boolean changed = store.saveBond(bond, record.id());
        changed |= store.saveIssuance(store.findBond(bond.codeType, bond.code), "auction", auctionDate, issueDate,
                amount, price, lowestPrice, yield, bids, record.id());
        return Outcome.changed(changed);
    }

    private static Bond createBond(Auction auction) throws ConversionException {
        boolean reopening = auction.flag("reopening");
        Bond bond = new Bond();
        bond.codeType = ReferenceData.Provider.CUSIP;
        bond.code = auction.required("cusip");
        bond.issuer = "United States of America";
        bond.country = "US";
        bond.currency = "USD";
        bond.maturity = auction.date("maturity_date");
        bond.issueDate = auction.date("issue_date");
        if (reopening) {
            // Unknown for some old securities whose first auction is not in the data.
            bond.issueDate = auction.optionalDate("original_issue_date");
        }
        bond.denomination = auction.number("min_to_issue");
        bond.useOfProceeds = "none";
        String type = auction.required("security_type");
        bond.convention = type.equals("Bill") ? "US_BILL" : "US_GOVT";
        if (type.equals("Bill")) {
            bond.kind = Bond.Kind.ZERO;
            bond.interestStart = bond.issueDate != null ? bond.issueDate : auction.date("issue_date");
            bond.daycount = "ACT_360";
            bond.description = "US Treasury Bill " + bond.maturity;
            return bond;
        }
        LocalDate original = auction.optionalDate("original_dated_date");
        bond.interestStart = original != null ? original : auction.date("dated_date");
        bond.firstPayment = reopening ? null : auction.optionalDate("first_int_payment_date");
        bond.frequency = switch (auction.required("int_payment_frequency")) {
            case "Annual" -> 1;
            case "Semi-Annual" -> 2;
            case "Quarterly" -> 4;
            default -> throw new ConversionException(
                    "Unknown payment frequency: " + auction.required("int_payment_frequency"));
        };
        if (auction.flag("floating_rate")) {
            bond.kind = Bond.Kind.FLOATING;
            bond.spread = auction.percent("spread");
            bond.floor = BigDecimal.ZERO;
            bond.reference = "13-week Treasury bill, high rate at auction";
            bond.fixingMethod = "average";
            bond.daycount = "ACT_360";
            bond.description = "US Treasury Floating Rate Note " + bond.maturity;
            return bond;
        }
        bond.rate = auction.percent("int_rate");
        if (bond.rate == null) {
            throw new ConversionException("The coupon is missing");
        }
        bond.daycount = "ACT_ACT_ICMA";
        boolean inflation = auction.flag("inflation_index_security");
        bond.kind = inflation ? Bond.Kind.INFLATION : Bond.Kind.FIXED;
        if (inflation) {
            bond.reference = "CPI-U, U.S. city average, not seasonally adjusted";
            bond.indexBase = auction.number("ref_cpi_on_dated_date");
            bond.indexLag = 3;
        }
        if (auction.flag("callable")) {
            bond.callDate = auction.date("call_date");
            bond.callNoticeDays = 120;
        }
        bond.description = "US Treasury " + (inflation ? "Inflation-Protected " : "") + type + " "
                + Values.plain(bond.rate.movePointRight(2)) + "% " + bond.maturity;
        return bond;
    }

    /** An auction as sent by the API: all values are texts, missing values are the text null. */
    private static class Auction {

        private final JsonNode node;

        Auction(String content) throws ConversionException {
            try {
                this.node = JSON.readTree(content);
            } catch (JsonProcessingException e) {
                throw new ConversionException("Invalid JSON");
            }
        }

        String text(String field) {
            String value = node.path(field).asText("").trim();
            return value.isEmpty() || value.equals("null") ? null : value;
        }

        String required(String field) throws ConversionException {
            String value = text(field);
            if (value == null) {
                throw new ConversionException("Missing value: " + field);
            }
            return value;
        }

        boolean flag(String field) {
            return "Yes".equals(text(field));
        }

        BigDecimal number(String field) throws ConversionException {
            String value = text(field);
            return value == null ? null : Values.number(value);
        }

        BigDecimal percent(String field) throws ConversionException {
            BigDecimal value = number(field);
            return value == null ? null : Values.percent(value);
        }

        LocalDate date(String field) throws ConversionException {
            return Values.date(required(field));
        }

        LocalDate optionalDate(String field) throws ConversionException {
            return text(field) == null ? null : date(field);
        }
    }
}
