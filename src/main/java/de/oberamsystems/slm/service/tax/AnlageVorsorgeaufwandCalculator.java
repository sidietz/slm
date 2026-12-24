package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageVorsorgeaufwandCalculator implements TaxAnlageCalculator {

	private static final BigDecimal RV_MAX_SINGLE = new BigDecimal("29344.00");
	private static final BigDecimal SONSTIGE_CAP_SINGLE = new BigDecimal("1900.00");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.VORSORGEAUFWAND;
	}

	@Override
	public String getDisplayName() {
		return "Anlage Vorsorgeaufwand (RV, Basis-KV/PV, AV, Haftpflicht)";
	}

	@Override
	public int getSortOrder() {
		return 40;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal rvAndRuerup = ctx.sumSubcategory(TaxAnlageCode.VORSORGEAUFWAND, TaxItemDirection.EXPENSE,
				"RV_BEITRAG", "RUERUP_BASISRENTE");
		BigDecimal basisKv = ctx.sumSubcategory(TaxAnlageCode.VORSORGEAUFWAND, TaxItemDirection.EXPENSE, "BASIS_KV");
		BigDecimal basisPv = ctx.sumSubcategory(TaxAnlageCode.VORSORGEAUFWAND, TaxItemDirection.EXPENSE, "BASIS_PV");
		BigDecimal sonstige = ctx.sumSubcategory(TaxAnlageCode.VORSORGEAUFWAND, TaxItemDirection.EXPENSE,
				"AV_BEITRAG", "SONSTIGE_VORSORGE");

		if (rvAndRuerup.signum() == 0 && basisKv.signum() == 0 && basisPv.signum() == 0 && sonstige.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal mult = ctx.isJoint() ? BigDecimal.valueOf(2) : BigDecimal.ONE;
		BigDecimal rvDeductible = rvAndRuerup.min(RV_MAX_SINGLE.multiply(mult)).setScale(2, RoundingMode.HALF_UP);
		BigDecimal basisKvPv = basisKv.add(basisPv).setScale(2, RoundingMode.HALF_UP);
		BigDecimal sonstigeCap = SONSTIGE_CAP_SINGLE.multiply(mult);
		BigDecimal remainingCap = sonstigeCap.subtract(basisKvPv).max(BigDecimal.ZERO);
		BigDecimal sonstigeDeductible = sonstige.min(remainingCap).setScale(2, RoundingMode.HALF_UP);

		BigDecimal totalDeductible = rvDeductible.add(basisKvPv).add(sonstigeDeductible).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		if (rvAndRuerup.signum() > 0) {
			lines.add(new AnlageLineItem("Altersvorsorge (RV / Rürup)", rvDeductible, "100% deductible up to statutory cap"));
		}
		if (basisKvPv.signum() > 0) {
			lines.add(new AnlageLineItem("Basis-Kranken- & Pflegeversicherung", basisKvPv, "100% deductible"));
		}
		if (sonstige.signum() > 0) {
			lines.add(new AnlageLineItem("Sonstige Vorsorgeaufwendungen (AV, Haftpflicht)", sonstigeDeductible,
					"Capped at " + sonstigeCap + " € after Basis-KV/PV"));
		}
		lines.add(new AnlageLineItem("Total Deductible Vorsorgeaufwendungen", totalDeductible, "Deducted from GdE"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, totalDeductible, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
