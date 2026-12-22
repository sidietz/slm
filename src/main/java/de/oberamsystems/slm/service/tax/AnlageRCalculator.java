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
public class AnlageRCalculator implements TaxAnlageCalculator {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal WK_PAUSCHBETRAG_R = new BigDecimal("102.00");

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.R;
	}

	@Override
	public String getDisplayName() {
		return "Anlage R — Renteneinkünfte (GRV, Basisrente, Privatrente, Riester, Betriebsrente)";
	}

	@Override
	public int getSortOrder() {
		return 15;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		BigDecimal grvGross = ctx.sumSubcategory(TaxAnlageCode.R, TaxItemDirection.INCOME, "GESETZLICHE_RENTE");
		BigDecimal basisrenteGross = ctx.sumSubcategory(TaxAnlageCode.R, TaxItemDirection.INCOME, "BASISRENTE_RUERUP");
		BigDecimal privatrenteGross = ctx.sumSubcategory(TaxAnlageCode.R, TaxItemDirection.INCOME, "PRIVATE_RENTE");
		BigDecimal fullTaxGross = ctx.sumSubcategory(TaxAnlageCode.R, TaxItemDirection.INCOME,
				"RIESTER_RENTE", "BETRIEBSRENTE");

		if (grvGross.signum() == 0 && basisrenteGross.signum() == 0
				&& privatrenteGross.signum() == 0 && fullTaxGross.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		TaxDeclaration td = ctx.declaration();
		BigDecimal besteuerungsanteilPct = td.getPensionTaxablePct();
		BigDecimal ertragsanteilPct = td.getPrivatePensionErtragsanteilPct();

		// § 22 Nr. 1 S. 3 Buchst. a aa EStG: Gesetzliche Rente AND Basisrente (Rürup) -> Besteuerungsanteil
		BigDecimal grvTaxable = pct(grvGross, besteuerungsanteilPct);
		BigDecimal basisrenteTaxable = pct(basisrenteGross, besteuerungsanteilPct);
		// § 22 Nr. 1 S. 3 Buchst. a bb EStG: ONLY Privatrente -> Ertragsanteil
		BigDecimal privatrenteTaxable = pct(privatrenteGross, ertragsanteilPct);
		BigDecimal fullTaxable = fullTaxGross.setScale(2, RoundingMode.HALF_UP);

		BigDecimal totalTaxableBeforeWk = grvTaxable.add(basisrenteTaxable).add(privatrenteTaxable).add(fullTaxable)
				.setScale(2, RoundingMode.HALF_UP);
		BigDecimal appliedWk = WK_PAUSCHBETRAG_R.min(totalTaxableBeforeWk);
		BigDecimal netIncomeR = totalTaxableBeforeWk.subtract(appliedWk).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		if (grvGross.signum() > 0) {
			lines.add(new AnlageLineItem("Gesetzliche Rente (GRV)", grvTaxable,
					grvGross + " € × " + besteuerungsanteilPct + "% Besteuerungsanteil"));
		}
		if (basisrenteGross.signum() > 0) {
			lines.add(new AnlageLineItem("Basisrente / Rürup-Rente", basisrenteTaxable,
					basisrenteGross + " € × " + besteuerungsanteilPct + "% Besteuerungsanteil (§ 22 a aa)"));
		}
		if (privatrenteGross.signum() > 0) {
			lines.add(new AnlageLineItem("Privatrente (Ertragsanteil)", privatrenteTaxable,
					privatrenteGross + " € × " + ertragsanteilPct + "% Ertragsanteil (§ 22 a bb)"));
		}
		if (fullTaxGross.signum() > 0) {
			lines.add(new AnlageLineItem("Riester- / Betriebsrente (100%)", fullTaxable, "Nachgelagerte Besteuerung"));
		}
		lines.add(new AnlageLineItem("Werbungskosten-Pauschbetrag (Anlage R)", appliedWk.negate(), "102,00 € Pauschbetrag"));
		lines.add(new AnlageLineItem("Steuerpflichtige Renteneinkünfte", netIncomeR, "Added to Summe der Einkünfte"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				netIncomeR, BigDecimal.ZERO, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}

	private static BigDecimal pct(BigDecimal base, BigDecimal pct) {
		return base.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
	}
}
