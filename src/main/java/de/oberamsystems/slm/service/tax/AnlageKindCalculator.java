package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageKindCalculator implements TaxAnlageCalculator {

	private static final BigDecimal CHILDCARE_PCT = new BigDecimal("0.80");
	private static final BigDecimal CHILDCARE_CAP_PER_CHILD = new BigDecimal("4800.00");
	private static final BigDecimal TUITION_PCT = new BigDecimal("0.30");
	private static final BigDecimal TUITION_CAP_PER_CHILD = new BigDecimal("5000.00");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.KIND;
	}

	@Override
	public String getDisplayName() {
		return "Anlage Kind — Kinderfreibetrag, Kindergeld & Kinderbetreuung (§ 31 EStG)";
	}

	@Override
	public int getSortOrder() {
		return 60;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		TaxDeclaration td = ctx.declaration();
		short children = td.getChildrenCount();
		BigDecimal childcareGross = ctx.sumSubcategory(TaxAnlageCode.KIND, TaxItemDirection.EXPENSE, "KINDERBETREUUNG");
		BigDecimal tuitionGross = ctx.sumSubcategory(TaxAnlageCode.KIND, TaxItemDirection.EXPENSE, "SCHULGELD");

		if (children <= 0 && childcareGross.signum() == 0 && tuitionGross.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal childMult = BigDecimal.valueOf(Math.max(1, children));
		BigDecimal childcareDeductible = childcareGross.multiply(CHILDCARE_PCT)
				.min(CHILDCARE_CAP_PER_CHILD.multiply(childMult))
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal tuitionDeductible = tuitionGross.multiply(TUITION_PCT)
				.min(TUITION_CAP_PER_CHILD.multiply(childMult))
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal totalChildExpenses = childcareDeductible.add(tuitionDeductible).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Children Count", BigDecimal.valueOf(children),
				"Günstigerprüfung (Kinderfreibetrag vs. Kindergeld) evaluated in summary"));
		if (childcareGross.signum() > 0) {
			lines.add(new AnlageLineItem("Kinderbetreuungskosten (80%)", childcareDeductible,
					"Capped at 4.800 € per child"));
		}
		if (tuitionGross.signum() > 0) {
			lines.add(new AnlageLineItem("Schulgeld (30%)", tuitionDeductible,
					"Capped at 5.000 € per child"));
		}

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, totalChildExpenses, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
