package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageAvCalculator implements TaxAnlageCalculator {

	private static final BigDecimal RIESTER_CAP_SINGLE = new BigDecimal("2100.00");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.AV;
	}

	@Override
	public String getDisplayName() {
		return "Anlage AV — Riester-Altersvorsorge (§ 10a EStG)";
	}

	@Override
	public int getSortOrder() {
		return 35;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal contributions = ctx.sumSubcategory(TaxAnlageCode.AV, TaxItemDirection.EXPENSE, "RIESTER_BEITRAG");
		BigDecimal zulage = ctx.declaration().getRiesterZulageReceived();

		if (contributions.signum() == 0 && zulage.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal cap = ctx.isJoint() ? RIESTER_CAP_SINGLE.multiply(BigDecimal.valueOf(2)) : RIESTER_CAP_SINGLE;
		BigDecimal candidateDeduction = contributions.add(zulage).min(cap).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Riester-Eigenbeiträge", contributions, "From /tax-items (Anlage AV)"));
		lines.add(new AnlageLineItem("Riester-Zulage (Grund- & Kinderzulage)", zulage, "Entered in Declaration Profile"));
		lines.add(new AnlageLineItem("Max. Sonderausgabenabzug (§ 10a EStG)", candidateDeduction,
				"Capped at " + cap + " € (Günstigerprüfung vs. Zulage applied in summary)"));

		// Returned via deductionFromGdEDelta; AnnualTaxDeclarationService runs Riester Günstigerprüfung
		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, candidateDeduction, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
