package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;

@Component
public class AnlageNCalculator implements TaxAnlageCalculator {

	private static final BigDecimal RATE_KM_1_20 = new BigDecimal("0.30");
	private static final BigDecimal RATE_KM_21_PLUS = new BigDecimal("0.38");
	private static final BigDecimal HOMEOFFICE_PER_DAY = new BigDecimal("6.00");
	private static final int HOMEOFFICE_MAX_DAYS = 210;

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.N;
	}

	@Override
	public String getDisplayName() {
		return "Anlage N — Nichtselbständige Arbeit";
	}

	@Override
	public int getSortOrder() {
		return 10;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		List<TaxItem> incomeItems = ctx.itemsFor(TaxAnlageCode.N, TaxItemDirection.INCOME);
		List<TaxItem> expenseItems = ctx.itemsFor(TaxAnlageCode.N, TaxItemDirection.EXPENSE);

		BigDecimal grossIncome = incomeItems.stream()
				.map(TaxItem::getEffectiveAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);

		BigDecimal itemExpenses = expenseItems.stream()
				.map(TaxItem::getEffectiveAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);

		TaxDeclaration td = ctx.declaration();
		BigDecimal pendler = computePendlerpauschale(td.getCommutingDays(), td.getCommutingKmOneWay());
		int hoDays = Math.min(Math.max(0, td.getHomeofficeDays()), HOMEOFFICE_MAX_DAYS);
		BigDecimal homeoffice = HOMEOFFICE_PER_DAY.multiply(BigDecimal.valueOf(hoDays)).setScale(2, RoundingMode.HALF_UP);

		BigDecimal actualWk = itemExpenses.add(pendler).add(homeoffice).setScale(2, RoundingMode.HALF_UP);
		if (grossIncome.compareTo(BigDecimal.ZERO) == 0 && actualWk.compareTo(BigDecimal.ZERO) == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		BigDecimal pauschbetrag = ctx.yearParams().getWerbungskostenpauschale();
		BigDecimal effectiveWk = actualWk.max(pauschbetrag).min(grossIncome.compareTo(BigDecimal.ZERO) > 0 ? grossIncome : actualWk);
		BigDecimal netIncomeN = grossIncome.subtract(effectiveWk).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Bruttoarbeitslohn (Anlage N Income)", grossIncome, incomeItems.size() + " item(s)"));
		lines.add(new AnlageLineItem("Werbungskosten (Itemized)", itemExpenses, expenseItems.size() + " item(s)"));
		if (pendler.compareTo(BigDecimal.ZERO) > 0) {
			lines.add(new AnlageLineItem("Pendlerpauschale", pendler,
					td.getCommutingDays() + " days × " + td.getCommutingKmOneWay() + " km"));
		}
		if (homeoffice.compareTo(BigDecimal.ZERO) > 0) {
			lines.add(new AnlageLineItem("Homeoffice-Pauschale", homeoffice, hoDays + " days × 6,00 €"));
		}
		lines.add(new AnlageLineItem(
				actualWk.compareTo(pauschbetrag) >= 0 ? "Applied Werbungskosten (Actual)" : "Applied Arbeitnehmer-Pauschbetrag",
				effectiveWk.negate(),
				"Pauschbetrag: " + pauschbetrag + " €"));
		lines.add(new AnlageLineItem("Einkünfte aus nichtselbständiger Arbeit", netIncomeN, "Added to Summe der Einkünfte"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				netIncomeN, BigDecimal.ZERO, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}

	private BigDecimal computePendlerpauschale(int days, int kmOneWay) {
		if (days <= 0 || kmOneWay <= 0) {
			return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}
		int first20 = Math.min(kmOneWay, 20);
		int beyond20 = Math.max(0, kmOneWay - 20);
		BigDecimal perDay = RATE_KM_1_20.multiply(BigDecimal.valueOf(first20))
				.add(RATE_KM_21_PLUS.multiply(BigDecimal.valueOf(beyond20)));
		return perDay.multiply(BigDecimal.valueOf(days)).setScale(2, RoundingMode.HALF_UP);
	}
}
