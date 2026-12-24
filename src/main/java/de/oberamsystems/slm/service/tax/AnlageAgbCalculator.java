package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageAgbCalculator implements TaxAnlageCalculator {

	private static final BigDecimal TIER1_LIMIT = new BigDecimal("15340.00");
	private static final BigDecimal TIER2_LIMIT = new BigDecimal("51130.00");
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.AGB;
	}

	@Override
	public String getDisplayName() {
		return "Anlage Außergewöhnliche Belastungen (§ 33 EStG)";
	}

	@Override
	public int getSortOrder() {
		return 80;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal totalAgb = ctx.sumSubcategory(TaxAnlageCode.AGB, TaxItemDirection.EXPENSE,
				"KRANKHEITSKOSTEN", "PFLEGEKOSTEN", "BEHINDERUNG", "BESTATTUNGSKOSTEN");
		if (totalAgb.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal gde = ctx.currentGdE().max(BigDecimal.ZERO);
		BigDecimal zumutbar = computeStagedZumutbareBelastung(
				gde, ctx.isJoint(), ctx.declaration().getChildrenCount());
		BigDecimal deductible = totalAgb.subtract(zumutbar).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Außergewöhnliche Belastungen (Total)", totalAgb, "Krankheits-, Pflege-, Bestattungskosten"));
		lines.add(new AnlageLineItem("Zumutbare Belastung (§ 33 Abs. 3 EStG, 3-Tier Staged)", zumutbar.negate(),
				"Based on GdE " + gde + " €, " + (ctx.isJoint() ? "Joint" : "Single") + ", " + ctx.declaration().getChildrenCount() + " child(ren)"));
		lines.add(new AnlageLineItem("Abziehbare außergewöhnliche Belastungen", deductible, "Deducted from GdE"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				BigDecimal.ZERO, deductible, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}

	/**
	 * Exact BFH/§ 33 Abs. 3 EStG 3-tier staged zumutbare Belastung calculation.
	 */
	public BigDecimal computeStagedZumutbareBelastung(BigDecimal gde, boolean isJoint, short childrenCount) {
		BigDecimal r1;
		BigDecimal r2;
		BigDecimal r3;
		if (childrenCount >= 3) {
			r1 = new BigDecimal("1");
			r2 = new BigDecimal("1");
			r3 = new BigDecimal("2");
		} else if (childrenCount >= 1) {
			r1 = new BigDecimal("2");
			r2 = new BigDecimal("3");
			r3 = new BigDecimal("4");
		} else if (isJoint) {
			r1 = new BigDecimal("4");
			r2 = new BigDecimal("5");
			r3 = new BigDecimal("6");
		} else {
			r1 = new BigDecimal("5");
			r2 = new BigDecimal("6");
			r3 = new BigDecimal("7");
		}

		BigDecimal part1 = gde.min(TIER1_LIMIT);
		BigDecimal part2 = gde.subtract(TIER1_LIMIT).max(BigDecimal.ZERO).min(TIER2_LIMIT.subtract(TIER1_LIMIT));
		BigDecimal part3 = gde.subtract(TIER2_LIMIT).max(BigDecimal.ZERO);

		return part1.multiply(r1).divide(HUNDRED, 2, RoundingMode.HALF_UP)
				.add(part2.multiply(r2).divide(HUNDRED, 2, RoundingMode.HALF_UP))
				.add(part3.multiply(r3).divide(HUNDRED, 2, RoundingMode.HALF_UP))
				.setScale(2, RoundingMode.HALF_UP);
	}
}
