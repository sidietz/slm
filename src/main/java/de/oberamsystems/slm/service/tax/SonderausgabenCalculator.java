package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class SonderausgabenCalculator implements TaxAnlageCalculator {

	private static final BigDecimal PARTY_34G_LIMIT_SINGLE = new BigDecimal("1650.00");
	private static final BigDecimal ERSTAUSBILDUNG_CAP = new BigDecimal("6000.00");
	private static final BigDecimal HALF = new BigDecimal("0.50");
	private static final BigDecimal TWENTY_PCT = new BigDecimal("0.20");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.SONDERAUSGABEN;
	}

	@Override
	public String getDisplayName() {
		return "Anlage Sonderausgaben (Spenden, Kirchensteuer, Erstausbildung)";
	}

	@Override
	public int getSortOrder() {
		return 30;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal charityDonations = ctx.sumSubcategory(TaxAnlageCode.SONDERAUSGABEN, TaxItemDirection.EXPENSE,
				"SPENDEN_GEMEINNUETZIG", "SPENDEN_KIRCHLICH");
		BigDecimal partyDonations = ctx.sumSubcategory(TaxAnlageCode.SONDERAUSGABEN, TaxItemDirection.EXPENSE,
				"SPENDEN_PARTEIEN");
		BigDecimal churchTaxPaid = ctx.sumSubcategory(TaxAnlageCode.SONDERAUSGABEN, TaxItemDirection.EXPENSE,
				"KIRCHENSTEUER_GEZAHLT");
		BigDecimal erstausbildung = ctx.sumSubcategory(TaxAnlageCode.SONDERAUSGABEN, TaxItemDirection.EXPENSE,
				"ERSTAUSBILDUNG").min(ERSTAUSBILDUNG_CAP);

		BigDecimal mult = ctx.isJoint() ? BigDecimal.valueOf(2) : BigDecimal.ONE;
		BigDecimal pauschbetrag = ctx.yearParams().getSonderausgabenpauschale().multiply(mult).setScale(2, RoundingMode.HALF_UP);

		// § 34g EStG: 50% direct tax credit on political party donations up to 1,650 € (3,300 € joint)
		BigDecimal partyLimit = PARTY_34G_LIMIT_SINGLE.multiply(mult);
		BigDecimal party34gBase = partyDonations.min(partyLimit);
		BigDecimal directTaxCredit34g = party34gBase.multiply(HALF).setScale(2, RoundingMode.HALF_UP);
		BigDecimal party10bDeductible = partyDonations.subtract(party34gBase).max(BigDecimal.ZERO).min(partyLimit);

		// § 10b Abs. 1 EStG: charitable donations capped at 20% of GdE (if GdE > 0)
		BigDecimal charityDeductible = ctx.currentGdE().compareTo(BigDecimal.ZERO) > 0
				? charityDonations.min(ctx.currentGdE().multiply(TWENTY_PCT).setScale(2, RoundingMode.HALF_UP))
				: charityDonations;

		BigDecimal totalItemized = charityDeductible.add(party10bDeductible).add(churchTaxPaid).add(erstausbildung)
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal appliedDeduction = totalItemized.max(pauschbetrag);

		boolean hasItems = charityDonations.signum() > 0 || partyDonations.signum() > 0
				|| churchTaxPaid.signum() > 0 || erstausbildung.signum() > 0;

		List<AnlageLineItem> lines = new ArrayList<>();
		if (charityDonations.signum() > 0) {
			lines.add(new AnlageLineItem("Gemeinnützige / kirchliche Spenden (§ 10b)", charityDeductible,
					"Capped at 20% of GdE"));
		}
		if (partyDonations.signum() > 0) {
			lines.add(new AnlageLineItem("Parteispenden — § 34g Direct Tax Credit (50%)", directTaxCredit34g,
					"Direct reduction of ESt (max " + partyLimit.multiply(HALF) + " €)"));
			if (party10bDeductible.signum() > 0) {
				lines.add(new AnlageLineItem("Parteispenden — § 10b Abs. 2 Excess Deduction", party10bDeductible,
						"Deducted from GdE"));
			}
		}
		if (churchTaxPaid.signum() > 0) {
			lines.add(new AnlageLineItem("Gezahlte Kirchensteuer", churchTaxPaid, "100% deductible"));
		}
		if (erstausbildung.signum() > 0) {
			lines.add(new AnlageLineItem("Erstausbildung / Studium", erstausbildung, "Max 6.000,00 €"));
		}
		lines.add(new AnlageLineItem(
				totalItemized.compareTo(pauschbetrag) >= 0 ? "Applied Sonderausgaben (Actual)" : "Applied Sonderausgaben-Pauschbetrag",
				appliedDeduction,
				"Pauschbetrag: " + pauschbetrag + " €"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), hasItems || ctx.currentGdE().signum() > 0,
				BigDecimal.ZERO, appliedDeduction, directTaxCredit34g,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
