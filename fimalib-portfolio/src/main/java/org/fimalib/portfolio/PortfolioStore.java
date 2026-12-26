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
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.fimalib.db.BondReader;
import org.fimalib.db.SwapConventionReader;
import org.fimalib.instrument.SwapConvention;
import org.fimalib.instrument.SwapRule;
import org.fimalib.instrument.Swaption;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.option.ExerciseStyle;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.PremiumStyle;

/**
 * Reads and changes the portfolios of one user. Every method checks the access
 * of this user: the owner may do everything, others need a grant for themselves
 * or for one of their groups. A portfolio without access looks as if it did not
 * exist.
 * 
 * Transactions are controlled by the caller. Only the methods that say so write
 * to the database.
 * 
 * @author Peter Werno
 */
public final class PortfolioStore {
    private static final int TYPE_SWAP = 23;
    private static final int TYPE_FRA = 26;
    private static final int TYPE_FLOATER = 27;
    private static final int TYPE_OPTION = 28;
    private static final int TYPE_RATE_OPTION = 29;
    private static final int TYPE_PORTFOLIO = 30;
    private static final int SCALE = 12;

    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }

    private final Connection connection;
    private final long userId;
    private final SwapConventionReader conventions;
    private final Map<Long, Holding> holdings = new HashMap<>();

    /**
     * @param connection (Connection) the FiMaLib database
     * @param userId (long) the number of the user in tblUsers. The caller has to
     * make sure that it is really this user.
     */
    public PortfolioStore(Connection connection, long userId) {
        this.connection = connection;
        this.userId = userId;
        this.conventions = new SwapConventionReader(connection, new BondReader(connection));
    }

    // ---- Portfolios and access ----

    /**
     * Creates a portfolio that belongs to this user. Writes to the database.
     * 
     * @param kind (String) real or model
     * @param currency (String) ISO code of the currency for totals
     * @param selection (String) name of the selection of prices, or null
     * @return the number of the portfolio (long)
     */
    public long create(String name, String kind, String currency, String selection) throws SQLException {
        this.checkUser();
        checkName(name);
        if (name.matches("\\d+")) throw new PortfolioException("The name must not be a number");
        if (!kind.equals("real") && !kind.equals("model")) throw new PortfolioException("Kind must be real or model, but is " + kind);
        long currencyId = this.currencyId(currency);
        if (!this.select("SELECT 1 FROM fimalib_static.tblPortfolios WHERE fldOwnerUserID = ? AND fldPortfolioName = ?",
                row -> 1, this.userId, name).isEmpty()) {
            throw new PortfolioException("You already have a portfolio " + name);
        }
        Long selectionId = null;
        if (selection != null) {
            List<Long> found = this.select("""
                    SELECT pkSelectionID FROM fimalib_static.tblSeriesSelections WHERE fldSelectionName = ?
                      AND (fldOwnerGroupID IS NULL OR fldOwnerGroupID IN
                          (SELECT pkfkGroupID FROM fimalib_user.tblUserGroups WHERE pkfkUserID = ?))""",
                    row -> row.getLong(1), selection, this.userId);
            if (found.size() != 1) throw new PortfolioException((found.isEmpty() ? "No selection " : "More than one selection ") + selection);
            selectionId = found.get(0);
        }

        // The name would be visible for everybody in tblInstruments
        long id = this.insertInstrument(TYPE_PORTFOLIO, "Portfolio");
        this.execute("""
                INSERT INTO fimalib_static.tblPortfolios (pkfkInstrumentID, fldPortfolioName, fldOwnerUserID, fldPortfolioKind,
                    fkBaseCurrencyID, fkSelectionID, fldCreated) VALUES (?, ?, ?, ?, ?, ?, ?)""",
                id, name, this.userId, kind, currencyId, selectionId, now());

        return id;
    }

    /** Returns the portfolios this user may read, own ones first. */
    public List<Portfolio> list() throws SQLException {
        return this.readPortfolios(null);
    }

    private List<Portfolio> readPortfolios(Long id) throws SQLException {
        return this.select("""
                SELECT p.pkfkInstrumentID, p.fldPortfolioName, p.fldOwnerUserID, p.fldPortfolioKind, c.fldISOCode, s.fldSelectionName,
                    ifnull(max(r.fldAction = 'write'), 0) AS fldWrite
                FROM fimalib_static.tblPortfolios p
                JOIN fimalib_user.tblUsers u ON u.pkUserID = ? AND u.fldDeleted IS NULL
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = p.fkBaseCurrencyID
                LEFT JOIN fimalib_static.tblSeriesSelections s ON s.pkSelectionID = p.fkSelectionID
                LEFT JOIN fimalib_static.tblPortfolioRights r ON r.fkPortfolioID = p.pkfkInstrumentID
                    AND (r.fldUserID = u.pkUserID OR r.fldGroupID IN
                        (SELECT m.pkfkGroupID FROM fimalib_user.tblUserGroups m WHERE m.pkfkUserID = u.pkUserID))
                WHERE (p.fldOwnerUserID = u.pkUserID OR r.pkRightID IS NOT NULL) AND (? IS NULL OR p.pkfkInstrumentID = ?)
                GROUP BY p.pkfkInstrumentID
                ORDER BY p.fldOwnerUserID <> u.pkUserID, p.fldPortfolioName, p.pkfkInstrumentID""",
                row -> new Portfolio(row.getLong(1), row.getString(2), row.getLong(3), row.getString(4), row.getString(5),
                        row.getString(6), row.getLong(3) == this.userId, row.getLong(3) == this.userId || row.getBoolean(7)),
                this.userId, id, id);
    }

    /**
     * Returns a portfolio this user may read.
     * 
     * @throws PortfolioException if there is none, or no access to it
     */
    public Portfolio get(long id) throws SQLException {
        List<Portfolio> found = this.readPortfolios(id);
        if (found.isEmpty()) throw new PortfolioException("No portfolio " + id);

        return found.get(0);
    }

    /**
     * Finds a portfolio by its name. An own portfolio comes before those of
     * other users.
     * 
     * @param name (String) the name, or the number as a text
     * @throws PortfolioException if there is none with access, or more than one
     */
    public Portfolio find(String name) throws SQLException {
        if (name.matches("\\d{1,18}")) return this.get(Long.parseLong(name));

        List<Portfolio> found = this.list().stream().filter(portfolio -> portfolio.name().equalsIgnoreCase(name)).toList();
        if (found.isEmpty()) throw new PortfolioException("No portfolio " + name);
        if (found.size() > 1 && !found.get(0).owned()) {
            throw new PortfolioException("Several users have shared a portfolio " + name + ", use its number: "
                    + String.join(", ", found.stream().map(portfolio -> String.valueOf(portfolio.id())).toList()));
        }

        return found.get(0);
    }

    private Portfolio getWritable(long id) throws SQLException {
        Portfolio portfolio = this.get(id);
        if (!portfolio.writable()) throw new PortfolioException("You may only read the portfolio " + portfolio.name());

        return portfolio;
    }

    private Portfolio getOwned(long id) throws SQLException {
        Portfolio portfolio = this.get(id);
        if (!portfolio.owned()) throw new PortfolioException("Only the owner can manage the access to " + portfolio.name());

        return portfolio;
    }

    /** Returns who has access besides the owner. Only the owner may see this. */
    public List<Grant> listGrants(long portfolioId) throws SQLException {
        this.getOwned(portfolioId);
        return this.select("""
                SELECT fldGroupID IS NOT NULL, ifnull(fldGroupID, fldUserID), fldAction = 'write' FROM fimalib_static.tblPortfolioRights
                WHERE fkPortfolioID = ? ORDER BY 1, 2""",
                row -> new Grant(row.getBoolean(1), row.getLong(2), row.getBoolean(3)), portfolioId);
    }

    /**
     * Gives a user or a group access, or changes it. Only the owner may do this.
     * Writes to the database.
     */
    public void grant(long portfolioId, Grant grant) throws SQLException {
        Portfolio portfolio = this.getOwned(portfolioId);
        if (!grant.group() && grant.holderId() == portfolio.ownerId()) throw new PortfolioException("The owner always has access");
        boolean known = !this.select(grant.group() ? "SELECT 1 FROM fimalib_user.tblGroups WHERE pkGroupID = ?"
                : "SELECT 1 FROM fimalib_user.tblUsers WHERE pkUserID = ? AND fldDeleted IS NULL", row -> 1, grant.holderId()).isEmpty();
        if (!known) throw new PortfolioException("No " + (grant.group() ? "group " : "user ") + grant.holderId());

        this.execute("INSERT INTO fimalib_static.tblPortfolioRights (fkPortfolioID, " + holderColumn(grant.group())
                + ", fldAction) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE fldAction = VALUES(fldAction)",
                portfolioId, grant.holderId(), grant.write() ? "write" : "read");
    }

    /**
     * Withdraws the access of a user or a group. A user can still have access
     * through a group. Writes to the database.
     */
    public void revoke(long portfolioId, boolean group, long holderId) throws SQLException {
        this.getOwned(portfolioId);
        if (this.execute("DELETE FROM fimalib_static.tblPortfolioRights WHERE fkPortfolioID = ? AND " + holderColumn(group) + " = ?",
                portfolioId, holderId) == 0) {
            throw new PortfolioException("The " + (group ? "group " : "user ") + holderId + " has no access of its own");
        }
    }

    private static String holderColumn(boolean group) {
        return group ? "fldGroupID" : "fldUserID";
    }

    private void checkUser() throws SQLException {
        if (this.select("SELECT 1 FROM fimalib_user.tblUsers WHERE pkUserID = ? AND fldDeleted IS NULL", row -> 1, this.userId).isEmpty()) {
            throw new PortfolioException("No user " + this.userId);
        }
    }

    // ---- Instruments and contracts ----

    /**
     * Adds a contract to a portfolio, anything but a future. It is only visible
     * with this portfolio. Writes to the database.
     * 
     * The start of a swaption is the usual one if it is missing, and the
     * multiplier of an option on a future that of the future.
     * 
     * @return true if it is new, false if the portfolio already has the same one
     */
    public boolean addContract(long portfolioId, Contract contract) throws SQLException {
        this.getWritable(portfolioId);
        checkName(contract.name());
        InstrumentKind kind = contract.kind();
        if (kind == InstrumentKind.OPTION) return this.addOption(portfolioId, contract);
        if (!kind.isAgreement() && kind != InstrumentKind.FLOATER) {
            throw new PortfolioException("A contract must be a swap, fra, floater, option, cap, floor or swaption. "
                    + "Futures are imported with their prices");
        }
        check(kind.isRateOption() == (contract.option() != null), "Only options have a strike");
        check(contract.option() == null || (contract.option().expiry() != null) == (kind == InstrumentKind.SWAPTION),
                "A swaption needs an expiry, caps and floors have none");
        if (kind == InstrumentKind.SWAPTION && contract.start() == null) {
            LocalDate expiry = contract.option().expiry();
            contract = new Contract(contract.name(), kind, contract.convention(), this.rule(contract.convention(), expiry).getSpotDate(expiry),
                    contract.end(), contract.rate(), contract.spread(), contract.payFixed(), contract.multiplier(), contract.option());
        }
        if (contract.start() == null) throw new PortfolioException("The start is missing");
        if ((contract.end() == null) != (kind == InstrumentKind.FRA)) {
            throw new PortfolioException(kind == InstrumentKind.FRA ? "The end of a FRA follows from its reference rate" : "The end is missing");
        }

        if (this.isKnown(portfolioId, contract)) return false;

        SwapRule rule = this.checkTerms(contract);
        long id = this.insertInstrument(switch (kind) {
            case SWAP -> TYPE_SWAP;
            case FRA -> TYPE_FRA;
            case CAP, FLOOR, SWAPTION -> TYPE_RATE_OPTION;
            default -> TYPE_FLOATER;
        }, switch (kind) {
            case SWAP -> "Swap";
            case FRA -> "Forward rate agreement";
            case CAP, FLOOR, SWAPTION -> "Cap, floor or swaption";
            default -> "Floating rate note";
        });
        boolean fixed = kind == InstrumentKind.SWAP || kind == InstrumentKind.FRA;
        OptionTerms option = contract.option();
        this.execute("""
                INSERT INTO fimalib_static.tblContracts (pkfkInstrumentID, fkPortfolioID, fldContractName, fldContractKind, fkCurrencyID,
                    fkConventionID, fldStartDate, fldEndDate, fldRate, fldSpread, fldPayFixed, fldStrike, fldExpiryDate)
                SELECT ?, ?, ?, ?, ?, pkConventionID, ?, ?, ?, ?, ?, ?, ? FROM fimalib_static.tblConventions WHERE fldConventionCode = ?""",
                id, portfolioId, contract.name(), kind.name().toLowerCase(Locale.ROOT),
                this.currencyId(rule.currency().getCurrencyCode()), contract.start(), contract.end(),
                fixed ? decimal(contract.rate()) : null, decimal(contract.spread()),
                fixed || kind == InstrumentKind.SWAPTION ? contract.payFixed() : null, option == null ? null : decimal(option.strike()),
                option == null ? null : option.expiry(), contract.convention());

        return true;
    }

    private boolean isKnown(long portfolioId, Contract contract) throws SQLException {
        List<Long> known = this.contractIds(portfolioId, contract.name());
        if (known.isEmpty()) return false;
        if (this.readContract(portfolioId, known.get(0)).equals(contract)) return true;

        throw new PortfolioException("The portfolio already has a different contract " + contract.name());
    }

    /** Adds an option on a share, an index or a future. */
    private boolean addOption(long portfolioId, Contract contract) throws SQLException {
        OptionTerms terms = contract.option();
        check(terms != null && terms.underlying() != null, "The underlying is missing");
        check(contract.convention() == null && contract.start() == null && contract.end() == null && contract.rate() == 0
                && contract.spread() == 0 && !contract.payFixed(), "An option has no convention, start, end, rate, spread and payfixed");
        check(terms.type() != null && terms.style() != null && terms.premium() != null && terms.expiry() != null,
                "Type, style, premium or expiry is missing");
        check(terms.strike() > 0, "The strike must be greater than 0");

        OptionTerms.Underlying underlying = terms.underlying();
        double multiplier = contract.multiplier();
        if (underlying.kind() == OptionTerms.UnderlyingKind.FUTURE) {
            check(multiplier == 0 || multiplier == underlying.multiplier(), "The multiplier must be that of the future");
            multiplier = underlying.multiplier();
            check(!terms.expiry().isAfter(underlying.lastTradingDay()), "The option expires after the last trading day of the future");
        }
        else check(!terms.isMargined(), "Only options on futures have a margined premium");
        check(multiplier > 0, "The multiplier is missing, i.e. the number of shares for one option");

        Contract complete = new Contract(contract.name(), contract.kind(), null, null, null, 0, 0, false, multiplier, terms);
        if (this.isKnown(portfolioId, complete)) return false;

        long id = this.insertInstrument(TYPE_OPTION, "Option");
        this.execute("""
                INSERT INTO fimalib_static.tblContracts (pkfkInstrumentID, fkPortfolioID, fldContractName, fldContractKind, fkCurrencyID,
                    fldMultiplier, fkUnderlyingID, fldOptionType, fldExerciseStyle, fldPremiumStyle, fldStrike, fldExpiryDate)
                VALUES (?, ?, ?, 'option', ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, portfolioId, contract.name(), this.currencyId(underlying.currency()), decimal(multiplier), underlying.id(),
                code(terms.type()), code(terms.style()), code(terms.premium()), decimal(terms.strike()), terms.expiry());

        return true;
    }

    private static String code(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Finds the share, equity index or future of an option.
     * 
     * @param code (String) a code such as the ISIN
     */
    public OptionTerms.Underlying findUnderlying(String code) throws SQLException {
        List<Long> found = this.select("SELECT DISTINCT fkInstrumentID FROM fimalib_static.tblInstrumentCodes WHERE fldCode = ?",
                row -> row.getLong(1), code);
        if (found.size() != 1) throw new PortfolioException((found.isEmpty() ? "No" : "More than one") + " underlying with the code " + code);

        return this.readUnderlying(found.get(0));
    }

    private OptionTerms.Underlying readUnderlying(long id) throws SQLException {
        List<OptionTerms.Underlying> found = this.select("""
                SELECT DISTINCT x.fldKind, c.fldISOCode, x.fldMultiplier, x.fldEndDate
                FROM (
                    SELECT 'SHARE' AS fldKind, fkCurrencyID, 0 AS fldMultiplier, NULL AS fldEndDate
                    FROM fimalib_static.tblShares WHERE pkfkInstrumentID = ?
                    UNION SELECT 'INDEX', fkCurrencyID, 0, NULL
                    FROM fimalib_static.tblReferenceRates WHERE pkfkInstrumentID = ? AND fldRateKind = 'equityIndex'
                    UNION SELECT 'FUTURE', fkCurrencyID, fldMultiplier, fldEndDate
                    FROM fimalib_static.tblContracts WHERE pkfkInstrumentID = ? AND fldContractKind = 'future') x
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = x.fkCurrencyID""",
                row -> new OptionTerms.Underlying(id, OptionTerms.UnderlyingKind.valueOf(row.getString(1)), row.getString(2),
                        row.getDouble(3), row.getObject(4, LocalDate.class)), id, id, id);
        if (found.size() != 1) {
            throw new PortfolioException(found.isEmpty() ? "The underlying must be a share, an equity index or a future"
                    : "The sources describe the underlying with different currencies");
        }

        return found.get(0);
    }

    private SwapRule rule(String code, LocalDate date) throws SQLException {
        if (code == null) throw new PortfolioException("The convention is missing");
        SwapConvention convention = this.conventions.readConvention(code);
        if (convention == null) throw new PortfolioException("No convention for swaps " + code);

        try {
            return convention.getRule(date);
        }
        catch (ValuationException ex) {
            throw new PortfolioException(ex.getMessage(), ex);
        }
    }

    /** Creates the contract once, so that wrong terms are noticed before the valuation. */
    private SwapRule checkTerms(Contract contract) throws SQLException {
        // Swaptions follow the rule that is valid when they are exercised
        SwapRule rule = this.rule(contract.convention(), contract.kind() == InstrumentKind.SWAPTION ? contract.option().expiry() : contract.start());
        if (contract.option() != null) check(contract.rate() == 0 && contract.spread() == 0, "Caps, floors and swaptions have a strike, but no rate and spread");

        try {
            switch (contract.kind()) {
                case SWAP -> rule.createSwap(contract.start(), contract.end(), contract.rate(), contract.spread(), 1, contract.payFixed());
                case FRA -> {
                    if (contract.spread() != 0) throw new PortfolioException("A FRA has no spread");
                    rule.createForwardRateAgreement(contract.start(), contract.rate(), 1);
                }
                case CAP, FLOOR -> rule.createCapFloor(OptionType.CALL, contract.start(), contract.end(), contract.option().strike(), 1);
                case SWAPTION -> new Swaption(rule.createSwap(contract.start(), contract.end(), contract.option().strike(), 0, 1,
                        contract.payFixed()), contract.option().expiry());
                default -> {
                    if (contract.rate() != 0) throw new PortfolioException("A floating rate note has a spread, but no rate");
                    rule.createFloatingRateNote(contract.start(), contract.end(), contract.spread());
                }
            }
            return rule;
        }
        catch (IllegalArgumentException ex) {
            throw new PortfolioException(ex.getMessage(), ex);
        }
    }

    private List<Long> contractIds(long portfolioId, String name) throws SQLException {
        return this.select("SELECT pkfkInstrumentID FROM fimalib_static.tblContracts WHERE fkPortfolioID = ? AND fldContractName = ?",
                row -> row.getLong(1), portfolioId, name);
    }

    /**
     * Returns the terms of a contract of this portfolio or of a listed future.
     */
    public Contract readContract(long portfolioId, long instrumentId) throws SQLException {
        this.get(portfolioId);
        List<Contract> found = this.select("""
                SELECT k.*, c.fldConventionCode FROM fimalib_static.tblContracts k
                LEFT JOIN fimalib_static.tblConventions c ON c.pkConventionID = k.fkConventionID
                WHERE k.pkfkInstrumentID = ? AND (k.fkPortfolioID IS NULL OR k.fkPortfolioID = ?)""",
                row -> new Contract(row.getString("fldContractName"), contractKind(row.getString("fldContractKind")),
                        row.getString("fldConventionCode"), row.getObject("fldStartDate", LocalDate.class),
                        row.getObject("fldEndDate", LocalDate.class), row.getDouble("fldRate"), row.getDouble("fldSpread"),
                        row.getBoolean("fldPayFixed"), row.getDouble("fldMultiplier"), this.readOption(row)), instrumentId, portfolioId);
        if (found.isEmpty()) throw new PortfolioException("No contract " + instrumentId);

        return found.get(0);
    }

    private OptionTerms readOption(ResultSet row) throws SQLException {
        if (row.getObject("fldStrike") == null) return null;
        double strike = row.getDouble("fldStrike");
        LocalDate expiry = row.getObject("fldExpiryDate", LocalDate.class);
        if (!row.getString("fldContractKind").equals("option")) return OptionTerms.onRate(strike, expiry);

        return new OptionTerms(OptionType.valueOf(row.getString("fldOptionType").toUpperCase(Locale.ROOT)),
                ExerciseStyle.valueOf(row.getString("fldExerciseStyle").toUpperCase(Locale.ROOT)),
                PremiumStyle.valueOf(row.getString("fldPremiumStyle").toUpperCase(Locale.ROOT)),
                this.readUnderlying(row.getLong("fkUnderlyingID")), strike, expiry);
    }

    private static InstrumentKind contractKind(String code) {
        return InstrumentKind.valueOf(code.toUpperCase(Locale.ROOT));
    }

    /** Finds a contract of the portfolio by its name, or any other instrument by its code. */
    private Holding findHolding(long portfolioId, String text, LocalDate date) throws SQLException {
        List<Long> found = this.contractIds(portfolioId, text);
        if (found.isEmpty()) {
            found = this.select("""
                    SELECT DISTINCT fkInstrumentID FROM fimalib_static.tblInstrumentCodes
                    WHERE fldCode = ? AND (fldStartDate IS NULL OR fldStartDate <= ?) AND (fldEndDate IS NULL OR fldEndDate >= ?)""",
                    row -> row.getLong(1), text, date, date);
        }
        if (found.isEmpty()) throw new PortfolioException("No contract and no instrument with the code " + text);
        if (found.size() > 1) throw new PortfolioException("More than one instrument with the code " + text);

        return this.readHolding(found.get(0));
    }

    private Holding readHolding(long id) throws SQLException {
        Holding holding = this.holdings.get(id);
        if (holding != null) return holding;

        List<Holding> found = this.select("""
                SELECT DISTINCT i.pkInstrumentID, ifnull(x.fldContractName, i.fldDescription), x.fldKind, c.fldISOCode, x.fkCurrencyID
                FROM (
                    SELECT pkfkInstrumentID, 'cash' AS fldKind, pkfkInstrumentID AS fkCurrencyID, NULL AS fldContractName
                    FROM fimalib_static.tblCurrencies WHERE pkfkInstrumentID = ?
                    UNION SELECT pkfkInstrumentID, 'bond', fkCurrencyID, NULL FROM fimalib_static.tblBonds WHERE pkfkInstrumentID = ?
                    UNION SELECT pkfkInstrumentID, 'share', fkCurrencyID, NULL FROM fimalib_static.tblShares WHERE pkfkInstrumentID = ?
                    UNION SELECT pkfkInstrumentID, fldContractKind, fkCurrencyID, fldContractName
                    FROM fimalib_static.tblContracts WHERE pkfkInstrumentID = ?) x
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = x.pkfkInstrumentID
                LEFT JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = x.fkCurrencyID""",
                row -> new Holding(row.getLong(1), row.getString(2), contractKind(row.getString(3)), row.getString(4), row.getLong(5)),
                id, id, id, id);
        if (found.isEmpty()) throw new PortfolioException("Instrument " + id + " cannot be held in a portfolio");
        if (found.size() > 1) throw new PortfolioException("The sources describe " + found.get(0).name() + " with different currencies");
        if (found.get(0).currency() == null) throw new PortfolioException(found.get(0).name() + " has no currency");

        this.holdings.put(id, found.get(0));
        return found.get(0);
    }

    private long currencyId(String code) throws SQLException {
        List<Long> found = this.select("SELECT pkfkInstrumentID FROM fimalib_static.tblCurrencies WHERE fldISOCode = ?",
                row -> row.getLong(1), code);
        if (found.size() != 1) throw new PortfolioException((found.isEmpty() ? "Unknown currency " : "More than one currency ") + code);

        return found.get(0);
    }

    // ---- Bookings ----

    /**
     * Adds a booking. Writes to the database.
     * 
     * @return true if it is new, false if the same booking already exists
     * @throws PortfolioException if the booking is incomplete or contradictory,
     * or if there is a different one with the same reference
     */
    public boolean book(long portfolioId, BookingRequest request) throws SQLException {
        this.getWritable(portfolioId);
        Booking booking = this.complete(portfolioId, request);

        List<Booking> known = this.select(BOOKINGS + "WHERE t.fkPortfolioID = ? AND t.fldReference = ?", this::readBooking,
                portfolioId, booking.reference());
        if (!known.isEmpty()) {
            if (same(known.get(0), booking)) return false;
            throw new PortfolioException("There is already a different booking " + booking.reference());
        }

        this.execute("""
                INSERT INTO fimalib_data.tblPortfolioTransactions (fkPortfolioID, fkInstrumentID, fldKind, fldTradeDate, fldSettlementDate,
                    fldQuantity, fldPrice, fldAccrued, fldFees, fldCashAmount, fkCurrencyID, fldReference, fldComment, fldUserID, fldRecorded)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                portfolioId, booking.holding().id(), booking.kind().getCode(), booking.tradeDate(), booking.settlementDate(),
                booking.quantity(), booking.price(), booking.accrued(), booking.fees(), booking.cashAmount(),
                this.currencyId(booking.currency()), booking.reference(), booking.comment(), this.userId, now());

        return true;
    }

    /**
     * Cancels a booking, which stays visible for earlier times of knowledge.
     * The corrected booking needs a new reference. Writes to the database.
     */
    public void reverse(long portfolioId, String reference, String comment) throws SQLException {
        this.getWritable(portfolioId);
        record Found(long id, boolean reversed) {
        }

        List<Found> found = this.select("""
                SELECT t.pkTransactionID, EXISTS (SELECT 1 FROM fimalib_data.tblPortfolioTransactions r WHERE r.fkReversesID = t.pkTransactionID)
                FROM fimalib_data.tblPortfolioTransactions t WHERE t.fkPortfolioID = ? AND t.fldReference = ?""",
                row -> new Found(row.getLong(1), row.getBoolean(2)), portfolioId, reference);
        if (found.isEmpty()) throw new PortfolioException("No booking " + reference);
        if (found.get(0).reversed) throw new PortfolioException("The booking " + reference + " is already reversed");

        this.execute("""
                INSERT INTO fimalib_data.tblPortfolioTransactions (fkPortfolioID, fkInstrumentID, fldKind, fldTradeDate, fldSettlementDate,
                    fldQuantity, fldPrice, fldAccrued, fldFees, fldCashAmount, fkCurrencyID, fkCounterpartyID, fldComment, fkReversesID,
                    fldUserID, fldRecorded)
                SELECT fkPortfolioID, fkInstrumentID, 'reversal', fldTradeDate, fldSettlementDate, -fldQuantity, fldPrice, -fldAccrued,
                    -fldFees, -fldCashAmount, fkCurrencyID, fkCounterpartyID, ?, pkTransactionID, ?, ?
                FROM fimalib_data.tblPortfolioTransactions WHERE pkTransactionID = ?""", comment, this.userId, now(), found.get(0).id);
    }

    private static final String BOOKINGS = """
            SELECT t.*, c.fldISOCode FROM fimalib_data.tblPortfolioTransactions t
            JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = t.fkCurrencyID
            """;

    /**
     * Returns the bookings in the order of their trade dates. Reversed bookings
     * and their reversals are missing.
     * 
     * @param until (LocalDate) the last trade date
     * @param knownAt (LocalDateTime) only bookings and reversals recorded up to
     * this time (UTC) count, null for all
     */
    public List<Booking> readBookings(long portfolioId, LocalDate until, LocalDateTime knownAt) throws SQLException {
        this.get(portfolioId);
        LocalDateTime time = knownAt == null ? LocalDateTime.of(9999, 1, 1, 0, 0) : knownAt;
        return this.select(BOOKINGS + """
                WHERE t.fkPortfolioID = ? AND t.fldTradeDate <= ? AND t.fldRecorded <= ? AND t.fldKind <> 'reversal'
                  AND NOT EXISTS (SELECT 1 FROM fimalib_data.tblPortfolioTransactions r
                      WHERE r.fkReversesID = t.pkTransactionID AND r.fldRecorded <= ?)
                ORDER BY t.fldTradeDate, t.pkTransactionID""", this::readBooking, portfolioId, until, time, time);
    }

    private Booking readBooking(ResultSet row) throws SQLException {
        return new Booking(this.readHolding(row.getLong("fkInstrumentID")), BookingKind.ofCode(row.getString("fldKind")),
                row.getObject("fldTradeDate", LocalDate.class), row.getObject("fldSettlementDate", LocalDate.class),
                row.getBigDecimal("fldQuantity"), row.getBigDecimal("fldPrice"), row.getBigDecimal("fldAccrued"),
                row.getBigDecimal("fldFees"), row.getBigDecimal("fldCashAmount"), row.getString("fldISOCode"),
                row.getString("fldReference"), row.getString("fldComment"));
    }

    private static boolean same(Booking a, Booking b) {
        return a.holding().equals(b.holding()) && a.kind() == b.kind() && a.tradeDate().equals(b.tradeDate())
                && a.settlementDate().equals(b.settlementDate()) && a.currency().equals(b.currency())
                && same(a.quantity(), b.quantity()) && same(a.price(), b.price()) && same(a.accrued(), b.accrued())
                && same(a.fees(), b.fees()) && same(a.cashAmount(), b.cashAmount());
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? Objects.equals(a, b) : a.compareTo(b) == 0;
    }

    /** Checks a booking and calculates the values that follow from the others. */
    private Booking complete(long portfolioId, BookingRequest request) throws SQLException {
        BookingKind kind = request.kind();
        check(request.reference() != null && !request.reference().isBlank(), "The reference is missing");
        check(request.reference().length() <= 256, "The reference is too long");
        check(request.tradeDate() != null, "The date is missing");
        for (BigDecimal value : new BigDecimal[] {request.quantity(), request.price(), request.accrued(), request.fees(), request.amount()}) {
            check(value == null || value.stripTrailingZeros().scale() <= SCALE, "A number has more than " + SCALE + " decimals");
        }

        Holding holding = this.findHolding(portfolioId, request);
        if (request.currency() != null && !request.currency().equals(holding.currency())) {
            throw new PortfolioException(holding.name() + " is in " + holding.currency() + ", but the booking in " + request.currency()
                    + ". Book the exchange of the currencies separately");
        }
        InstrumentKind type = holding.kind();
        Contract contract = type == InstrumentKind.OPTION || type == InstrumentKind.FUTURE ? this.readContract(portfolioId, holding.id()) : null;
        boolean margined = contract != null && contract.isMargined();
        boolean allowed = switch (kind) {
            case BUY, SELL -> type != InstrumentKind.CASH;
            case COUPON, REDEMPTION -> type.isNote();
            case DIVIDEND, SPLIT -> type == InstrumentKind.SHARE;
            case INTEREST -> type.isAgreement() && type != InstrumentKind.SWAPTION || type == InstrumentKind.CASH;
            case MARGIN -> margined;
            case EXERCISE, EXPIRY -> type == InstrumentKind.OPTION || type == InstrumentKind.SWAPTION;
            case EXCHANGE -> type == InstrumentKind.CASH;
            case DEPOSIT, WITHDRAWAL, FEE -> true;
        };
        check(allowed, "A " + kind.getCode() + " does not fit to " + holding.name());

        boolean trade = kind == BookingKind.BUY || kind == BookingKind.SELL;
        boolean transfer = kind == BookingKind.DEPOSIT || kind == BookingKind.WITHDRAWAL;
        boolean settles = type.isNote() || type == InstrumentKind.SHARE;
        LocalDate settlement = request.settlementDate();
        if (settlement == null) {
            check(!(trade && settles), "The settlement date is missing");
            settlement = request.tradeDate();
        }
        check(!settlement.isBefore(request.tradeDate()), "The settlement date is before the trade date");
        // A payment counts from its date on, before it is part of the price
        check(trade || transfer || kind == BookingKind.DIVIDEND || settlement.equals(request.tradeDate()),
                "A " + kind.getCode() + " has only one date");

        // The sign decides for these kinds, all others have one direction
        boolean signedQuantity = kind == BookingKind.SPLIT || kind == BookingKind.EXERCISE || kind == BookingKind.EXPIRY;
        boolean moves = type != InstrumentKind.CASH && (trade || transfer) || kind == BookingKind.REDEMPTION || signedQuantity;
        BigDecimal quantity = request.quantity();
        if (moves) {
            check(quantity != null && (quantity.signum() > 0 || signedQuantity && quantity.signum() < 0),
                    signedQuantity ? "The change of the quantity is missing" : "The quantity must be greater than 0");
        }
        else check(quantity == null, "A " + kind.getCode() + " of money has an amount, but no quantity");

        BigDecimal price = request.price();
        if (kind == BookingKind.REDEMPTION && price == null) price = BigDecimal.valueOf(100);
        boolean priced = trade && !type.isAgreement() || transfer && margined;
        check(!priced || price != null, "The price is missing");
        check(price == null || priced || kind == BookingKind.REDEMPTION || transfer && (settles || type == InstrumentKind.OPTION), "There must be no price");
        // Prices of futures can be negative, those of securities cannot
        check(price == null || price.signum() >= 0 || type == InstrumentKind.FUTURE, "The price must not be negative");

        BigDecimal accrued = request.accrued();
        check(accrued == null || trade && type.isNote(), "There must be no accrued interest");
        check(accrued != null || !trade || !type.isNote() || !this.hasInterest(holding),
                "The accrued interest is missing. Enter the amount, or 0 if there is none");
        BigDecimal fees = request.fees();
        check(fees == null || fees.signum() >= 0 && (trade || kind == BookingKind.REDEMPTION), "Fees must not be negative and belong to a trade");

        BigDecimal cash = this.cashAmount(request, holding, contract, moves, price, fees);
        BigDecimal signed = !moves ? BigDecimal.ZERO : switch (kind) {
            case SELL, WITHDRAWAL, REDEMPTION -> quantity.negate();
            default -> quantity;
        };
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment();

        return new Booking(holding, kind, request.tradeDate(), settlement, signed, price, accrued, fees, cash, holding.currency(),
                request.reference(), comment);
    }

    private Holding findHolding(long portfolioId, BookingRequest request) throws SQLException {
        String text = request.instrument();
        if (text == null || text.isBlank()) {
            check(request.currency() != null, "The instrument or the currency is missing");
            return this.readHolding(this.currencyId(request.currency()));
        }
        boolean currency = !this.select("SELECT 1 FROM fimalib_static.tblCurrencies WHERE fldISOCode = ?", row -> 1, text).isEmpty();
        // A code or contract with the same three letters as a currency comes first
        if (currency && this.contractIds(portfolioId, text).isEmpty() && this.select(
                "SELECT 1 FROM fimalib_static.tblInstrumentCodes WHERE fldCode = ? LIMIT 1", row -> 1, text).isEmpty()) {
            return this.readHolding(this.currencyId(text));
        }

        return this.findHolding(portfolioId, text, request.tradeDate());
    }

    private boolean hasInterest(Holding holding) throws SQLException {
        return holding.kind() == InstrumentKind.FLOATER || this.select("""
                SELECT 1 FROM fimalib_static.tblLegPeriods WHERE pkfkInstrumentID = ? AND fldRateKind <> 'zero' LIMIT 1""",
                row -> 1, holding.id()).size() > 0;
    }

    /** Calculates the cash amount, or checks the one that was entered. */
    private BigDecimal cashAmount(BookingRequest request, Holding holding, Contract contract, boolean moves, BigDecimal price,
            BigDecimal fees) throws SQLException {
        BookingKind kind = request.kind();
        BigDecimal amount = request.amount();
        BigDecimal costs = fees == null ? BigDecimal.ZERO : fees;
        boolean trade = kind == BookingKind.BUY || kind == BookingKind.SELL;
        if (!moves) {
            check(amount != null && amount.signum() != 0, "The amount is missing");
            check(kind != BookingKind.DEPOSIT || amount.signum() > 0, "The amount of a deposit must be greater than 0");
            check(kind != BookingKind.WITHDRAWAL || amount.signum() < 0, "The amount of a withdrawal must be less than 0");
            return amount;
        }
        if (kind == BookingKind.EXERCISE && (contract == null || !contract.isMargined())) {
            // Without an amount, the delivery is booked separately
            return amount == null ? BigDecimal.ZERO : amount;
        }
        if (!trade && kind != BookingKind.REDEMPTION) {
            check(amount == null || amount.signum() == 0, "There must be no amount, no money is moved");
            return BigDecimal.ZERO;
        }
        // The upfront payment of an agreement cannot be calculated
        check(amount != null || !holding.kind().isRateOption(), "The amount is missing. Enter the premium, or 0 if there is none");
        if (holding.kind().isAgreement()) return amount == null ? costs.negate() : amount;

        BigDecimal value = BigDecimal.ZERO;
        if (contract == null || !contract.isMargined()) {
            value = request.quantity().multiply(price);
            if (contract != null) value = value.multiply(decimal(contract.multiplier()));
            if (holding.kind().isNote()) value = value.movePointLeft(2);
            if (request.accrued() != null) value = value.add(request.accrued());
        }
        int decimals = this.select("SELECT ifnull(fldDecimals, 2) FROM fimalib_static.tblCurrencies WHERE pkfkInstrumentID = ?",
                row -> row.getInt(1), holding.currencyId()).get(0);
        BigDecimal expected = (kind == BookingKind.BUY ? value.negate() : value).subtract(costs).setScale(decimals, RoundingMode.HALF_UP);
        check(amount == null || amount.subtract(expected).abs().compareTo(BigDecimal.ONE.movePointLeft(decimals)) <= 0,
                "The amount should be " + expected.toPlainString() + ", but is " + (amount == null ? "" : amount.toPlainString()));

        return amount == null ? expected : amount;
    }

    // ---- Helpers ----

    private static void check(boolean condition, String message) {
        if (!condition) throw new PortfolioException(message);
    }

    private static void checkName(String name) {
        check(name != null && !name.isBlank() && name.equals(name.strip()) && name.length() <= 256, "The name must have 1 to 256 characters");
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    private long insertInstrument(int type, String description) throws SQLException {
        try (PreparedStatement statement = this.connection.prepareStatement("""
                INSERT INTO fimalib_static.tblInstruments (fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
                VALUES (?, ?, 'local', 'active')""", Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, type);
            statement.setString(2, description);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private int execute(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = this.connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            return statement.executeUpdate();
        }
    }

    private <T> List<T> select(String sql, RowReader<T> reader, Object... parameters) throws SQLException {
        try (PreparedStatement statement = this.connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            try (ResultSet result = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (result.next()) rows.add(reader.read(result));
                return rows;
            }
        }
    }
}
