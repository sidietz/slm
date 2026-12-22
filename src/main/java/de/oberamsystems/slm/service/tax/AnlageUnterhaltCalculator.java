package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageUnterhaltCalculator implements TaxAnlageCalculator {

	private static final BigDecimal ANRECHNUNGSFREIBETRAG = new BigDecimal("624.00");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.UNTERHALT;
	}

	@Override
	public String getDisplayName() {
		return "Anlage Unterhalt — Unterhaltsleistungen an Bedürftige (§ 33a Abs. 1 EStG)";
	}

	@Override
	public int getSortOrder() {
		return 70;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal paid = ctx.sumSubcategory(TaxAnlageCode.UNTERHALT, TaxItemDirection.EXPENSE, "UNTERHALT_BEDUERFTIGE");
		if (paid.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal maxCap = ctx.yearParams().getGrundfreibetrag();
		BigDecimal recipientIncome = ctx.declaration().getUnterhaltRecipientOwnIncome();
		BigDecimal incomeOffset = recipientIncome.subtract(ANRECHNUNGSFREIBETRAG).max(BigDecimal.ZERO);
		BigDecimal effectiveCap = maxCap.subtract(incomeOffset).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
		BigDecimal deductible = paid.min(effectiveCap).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Gezahlter Unterhalt", paid, "Max cap = Grundfreibetrag (" + maxCap + " €)"));
		if (incomeOffset.signum() > 0) {
			lines.add(new AnlageLineItem("Anrechnung eigenes Einkommen Empfänger (> 624 €)", incomeOffset.negate(),
					"Reduces maximum deductible cap to " + effectiveCap + " €"));
		}
		lines.add(new AnlageLineItem("Abziehbarer Unterhalt (§ 33a EStG)", deductible, "Deducted from GdE"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, deductible, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
