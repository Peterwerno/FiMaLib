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
package org.fimalib.marketdata;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.fimalib.instrument.BondFuture;
import org.fimalib.instrument.ConversionFactorMethod;
import org.fimalib.instrument.DeliverableBond;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the commands for bond futures: conversionFactor and
 * cheapestToDeliver.
 * 
 * @author Peter Werno
 */
final class FutureCommands {
    private interface FutureReader {
        BondFuture read(Frame frame);
    }

    private final MarketDataCompiler commands;

    FutureCommands(MarketDataCompiler commands) {
        this.commands = commands;
    }

    Statement conversionFactor(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        FutureReader reader = reader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);

        return this.commands.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), MarketDataCompiler.string(source, frame));
            BondFuture future = reader.read(frame);
            into.store(frame, SwapCommands.calculate(() -> future.getConversionFactor(fixed(bond))));
        });
    }

    Statement cheapestToDeliver(ScriptElement element, ScriptCompiler compiler) {
        Expression bonds = compiler.formula(element, "bonds", Type.INT_LIST);
        Expression prices = compiler.formula(element, "prices", Type.DOUBLE_LIST);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression futurePrice = compiler.formula(element, "futurePrice", Type.DOUBLE);
        Expression repoRate = compiler.formula(element, "repoRate", Type.DOUBLE);
        if ((futurePrice == null) == (repoRate == null)) throw element.error("Either futurePrice or repoRate is needed");
        FutureReader reader = reader(element, compiler);
        Variable into = compiler.target(element, "into", Type.INT);
        Variable factor = compiler.target(element, "factor", Type.DOUBLE);
        Variable impliedRepo = compiler.target(element, "impliedRepo", Type.DOUBLE);
        Variable grossBasis = compiler.target(element, "grossBasis", Type.DOUBLE);
        Variable fairPrice = compiler.target(element, "fairPrice", Type.DOUBLE);
        if (futurePrice == null && (impliedRepo != null || grossBasis != null)) throw element.error("impliedRepo and grossBasis need futurePrice");
        if (repoRate == null && fairPrice != null) throw element.error("fairPrice needs repoRate");

        return this.commands.command(element, (frame, data) -> {
            List<?> ids = bonds.list(frame);
            List<?> given = prices.list(frame);
            SwapCommands.checkSizes("bonds", ids, "prices", given);
            BondFuture future = reader.read(frame);
            List<DeliverableBond> deliverable = new ArrayList<>();
            LocalDate settlement = null;
            for (int i = 0; i < ids.size(); i++) {
                BondData bond = data.readBond((long) ids.get(i), MarketDataCompiler.string(source, frame));
                LocalDate date = SwapCommands.calculate(() -> bond.convention().getRule(data.getTradeDate()).getSettlementDate(data.getTradeDate()));
                if (settlement != null && !settlement.equals(date)) throw new ScriptException("The bonds have different settlement dates");
                settlement = date;
                deliverable.add(new DeliverableBond(fixed(bond), SwapCommands.number(given.get(i))));
            }
            frame.charge(100L * ids.size());

            LocalDate payment = settlement;
            double price = futurePrice != null ? futurePrice.number(frame)
                    : SwapCommands.calculate(() -> future.getFairPrice(deliverable, payment, repoRate.number(frame)));
            DeliverableBond cheapest = SwapCommands.calculate(() -> future.getCheapestToDeliver(deliverable, payment, price));
            into.store(frame, ids.get(deliverable.indexOf(cheapest)));
            if (factor != null) factor.store(frame, SwapCommands.calculate(() -> future.getConversionFactor(cheapest.bond())));
            if (impliedRepo != null) impliedRepo.store(frame, SwapCommands.calculate(() -> future.getImpliedRepoRate(cheapest, payment, price)));
            if (grossBasis != null) grossBasis.store(frame, SwapCommands.calculate(() -> future.getGrossBasis(cheapest, price)));
            MarketDataCompiler.store(fairPrice, frame, price);
        });
    }

    private static FixedRateBond fixed(BondData bond) {
        if (bond.bond() instanceof FixedRateBond fixed) return fixed;

        throw new ScriptException(bond.name() + " has no fixed coupons and cannot be delivered");
    }

    private static FutureReader reader(ScriptElement element, ScriptCompiler compiler) {
        Expression delivery = compiler.formula(element, "delivery", Type.DATE);
        Expression method = compiler.formula(element, "method", Type.STRING);
        Expression coupon = compiler.formula(element, "notionalCoupon", Type.DOUBLE);

        return frame -> SwapCommands.calculate(() -> new BondFuture(MarketDataCompiler.date(delivery, frame),
                coupon == null ? 0.06 : coupon.number(frame), method(MarketDataCompiler.string(method, frame))));
    }

    private static ConversionFactorMethod method(String name) {
        return switch (name) {
            case "eurex" -> ConversionFactorMethod.EUREX_ANNUAL;
            case "cbotQuarters" -> ConversionFactorMethod.CBOT_QUARTERS;
            case "cbotMonths" -> ConversionFactorMethod.CBOT_MONTHS;
            default -> throw new ScriptException("method must be eurex, cbotQuarters or cbotMonths, but is " + name);
        };
    }
}
