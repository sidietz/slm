package de.oberamsystems.slm.service.tax;

import java.math.BigDecimal;
import java.util.List;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxDeclaration;
import de.oberamsystems.slm.model.TaxFilingStatus;
import de.oberamsystems.slm.model.TaxItem;
import de.oberamsystems.slm.model.TaxItemDirection;
import de.oberamsystems.slm.model.TaxYearParameters;

/**
 * Modular SPI for German annual income tax Anlagen (ELSTER schedules).
 * Adding a new Anlage requires only implementing a @Component bean of this interface.
 */
public interface TaxAnlageCalculator {

	TaxAnlageCode getAnlageCode();

	String getDisplayName();

	int getSortOrder();

	AnlageCalculationResult calculate(TaxDeclarationContext context);

	record TaxDeclarationContext(
			int taxYear,
			TaxDeclaration declaration,
			TaxYearParameters yearParams,
			List<TaxItem> yearItems,
			BigDecimal currentGdE) {

		public boolean isJoint() {
			return declaration.getFilingStatus() == TaxFilingStatus.MARRIED_JOINT;
		}

		public List<TaxItem> itemsFor(TaxAnlageCode anlage, TaxItemDirection direction) {
			return yearItems.stream()
					.filter(i -> anlage.name().equalsIgnoreCase(i.getAnlageCode()))
					.filter(i -> i.getDirection() == direction)
					.toList();
		}

		public BigDecimal sumSubcategory(TaxAnlageCode anlage, TaxItemDirection direction, String... subcategoryCodes) {
			BigDecimal sum = BigDecimal.ZERO;
			for (TaxItem item : itemsFor(anlage, direction)) {
				for (String code : subcategoryCodes) {
					if (code.equalsIgnoreCase(item.getSubcategoryCode())) {
						sum = sum.add(item.getEffectiveAmount());
						break;
					}
				}
			}
			return sum;
		}
	}

	record AnlageLineItem(
			String label,
			BigDecimal amount,
			String note) {
	}

	record AnlageCalculationResult(
			TaxAnlageCode anlageCode,
			String displayName,
			boolean active,
			BigDecimal taxableIncomeDelta,
			BigDecimal deductionFromGdEDelta,
			BigDecimal directTaxCreditDelta,
			BigDecimal kapTaxableBase,
			BigDecimal kapFlatTax25,
			List<AnlageLineItem> lineItems) {

		public static AnlageCalculationResult empty(TaxAnlageCode code, String displayName) {
			return new AnlageCalculationResult(
					code, displayName, false,
					BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
					BigDecimal.ZERO, BigDecimal.ZERO, List.of());
		}
	}
}
