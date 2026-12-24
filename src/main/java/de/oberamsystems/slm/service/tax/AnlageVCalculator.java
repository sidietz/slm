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
public class AnlageVCalculator implements TaxAnlageCalculator {

	@Override
	public TaxAnlageCode getAnlageCode() {
		return TaxAnlageCode.V;
	}

	@Override
	public String getDisplayName() {
		return "Anlage V — Vermietung & Verpachtung";
	}

	@Override
	public int getSortOrder() {
		return 20;
	}

	@Override
	public AnlageCalculationResult calculate(TaxDeclarationContext ctx) {
		List<TaxItem> incomeItems = ctx.itemsFor(TaxAnlageCode.V, TaxItemDirection.INCOME);
		List<TaxItem> expenseItems = ctx.itemsFor(TaxAnlageCode.V, TaxItemDirection.EXPENSE);

		BigDecimal rentalIncome = incomeItems.stream()
				.map(TaxItem::getEffectiveAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);

		BigDecimal rentalExpenses = expenseItems.stream()
				.map(TaxItem::getEffectiveAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2, RoundingMode.HALF_UP);

		if (rentalIncome.signum() == 0 && rentalExpenses.signum() == 0) {
			return AnlageCalculationResult.empty(getAnlageCode(), getDisplayName());
		}

		// Rental losses (negative) are allowed and reduce Summe der Einkünfte (vertical loss offset)
		BigDecimal netRental = rentalIncome.subtract(rentalExpenses).setScale(2, RoundingMode.HALF_UP);

		List<AnlageLineItem> lines = new ArrayList<>();
		lines.add(new AnlageLineItem("Miet- & Nebenkosteneinnahmen", rentalIncome, incomeItems.size() + " item(s)"));
		lines.add(new AnlageLineItem("Werbungskosten (Zinsen, AfA, Erhaltung, NK)", rentalExpenses.negate(), expenseItems.size() + " item(s)"));
		lines.add(new AnlageLineItem("Einkünfte aus Vermietung & Verpachtung", netRental,
				netRental.signum() < 0 ? "Rental loss offsets other income" : "Added to Summe der Einkünfte"));

		return new AnlageCalculationResult(
				getAnlageCode(), getDisplayName(), true,
				netRental, BigDecimal.ZERO, BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, lines);
	}
}
