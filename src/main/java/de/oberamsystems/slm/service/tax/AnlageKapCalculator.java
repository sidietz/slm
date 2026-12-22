package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageKapCalculator implements TaxAnlageCalculator {

	private static final BigDecimal SPARER_PAUSCHBETRAG_SINGLE = new BigDecimal("1000.00");
	private static final BigDecimal ABGELTUNGSTEUER_RATE = new BigDecimal("0.25");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.KAP;
	}

	@Override
	public String getDisplayName() {
		return "Anlage KAP — Kapitalerträge (Sparer-Pauschbetrag & Günstigerprüfung)";
	}

	@Override
	public int getSortOrder() {
		return 50;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		List<TaxItem> kapIncome = ctx.itemsFor(TaxAnlageCode.KAP, TaxItemDirection.INCOME);
		BigDecimal kapGross = kapIncome.stream()
				.map(TaxItem::getEffectiveAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);

		if (kapGross.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal sparerPauschbetrag = ctx.isJoint()
				? SPARER_PAUSCHBETRAG_SINGLE.multiply(BigDecimal.valueOf(2))
				: SPARER_PAUSCHBETRAG_SINGLE;
		BigDecimal taxableKap = kapGross.subtract(sparerPauschbetrag).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
		BigDecimal flatTax25 = taxableKap.multiply(ABGELTUNGSTEUER_RATE).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Kapitalerträge (Zinsen, Dividenden, ETFs)", kapGross, kapIncome.size() + " item(s)"));
		lines.add(new AnlageLineItem("Sparer-Pauschbetrag", sparerPauschbetrag.negate(),
				ctx.isJoint() ? "Zusammenveranlagung (2.000 €)" : "Einzelveranlagung (1.000 €)"));
		lines.add(new AnlageLineItem("Steuerpflichtige Kapitalerträge", taxableKap,
				"Abgeltungsteuer 25% = " + flatTax25 + " € (Günstigerprüfung applied in summary)"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
				taxableKap, flatTax25, lines);
	}
}
