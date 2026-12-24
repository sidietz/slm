package de.oberamsystems.slm.util;

import java.util.List;
import java.util.Optional;

import de.oberamsystems.slm.model.TaxAnlageCode;
import de.oberamsystems.slm.model.TaxItemDirection;

/**
 * Type-safe 2-level German tax category & subcategory catalog mapping each entry
 * to its TaxItemDirection and target ELSTER Anlage.
 */
public final class TaxCategoryCatalog {

	public record TaxSubcategory(
			String code,
			String label,
			String categoryCode,
			String categoryLabel,
			TaxItemDirection direction,
			TaxAnlageCode anlage) {
	}

	public record TaxCategoryGroup(
			String code,
			String label,
			TaxItemDirection direction,
			TaxAnlageCode anlage,
			List<TaxSubcategory> subcategories) {
	}

	private static final List<TaxCategoryGroup> GROUPS = List.of(
			// ================= EXPENSES =================
			group("WERBUNGSKOSTEN_N", "Werbungskosten (Arbeitnehmer)", TaxItemDirection.EXPENSE, TaxAnlageCode.N, List.of(
					sub("ARBEITSMITTEL", "Arbeitsmittel (Laptop, Software, Büromaterial)"),
					sub("FACHLITERATUR", "Fachliteratur"),
					sub("FORTBILDUNG", "Fortbildung & Kurse"),
					sub("BEWERBUNGSKOSTEN", "Bewerbungskosten"),
					sub("ARBEITSZIMMER", "Häusliches Arbeitszimmer"),
					sub("KONTOFUEHRUNG", "Kontoführungsgebühren"),
					sub("SONSTIGE_WK_N", "Sonstige Werbungskosten (Anlage N)"))),
			group("SPENDEN", "Spenden & Mitgliedsbeiträge", TaxItemDirection.EXPENSE, TaxAnlageCode.SONDERAUSGABEN, List.of(
					sub("SPENDEN_GEMEINNUETZIG", "Gemeinnützige Spenden (§ 10b EStG)"),
					sub("SPENDEN_PARTEIEN", "Politische Parteien (§ 34g / § 10b EStG)"),
					sub("SPENDEN_KIRCHLICH", "Kirchliche Zwecke"))),
			group("SONDERAUSGABEN_SONST", "Sonderausgaben (Sonstige)", TaxItemDirection.EXPENSE, TaxAnlageCode.SONDERAUSGABEN, List.of(
					sub("KIRCHENSTEUER_GEZAHLT", "Gezahlte Kirchensteuer"),
					sub("ERSTAUSBILDUNG", "Erstausbildung / Studium (§ 10 Abs. 1 Nr. 7)"))),
			group("VORSORGEAUFWAND", "Vorsorgeaufwendungen", TaxItemDirection.EXPENSE, TaxAnlageCode.VORSORGEAUFWAND, List.of(
					sub("RV_BEITRAG", "Gesetzliche Rentenversicherung (RV)"),
					sub("RUERUP_BASISRENTE", "Rürup / Basisrente"),
					sub("BASIS_KV", "Basis-Krankenversicherung (GKV / PKV / Student)"),
					sub("BASIS_PV", "Pflegeversicherung (GPV / PPV)"),
					sub("AV_BEITRAG", "Arbeitslosenversicherung (AV)"),
					sub("SONSTIGE_VORSORGE", "Haftpflicht / Unfall / Berufsunfähigkeit"))),
			group("RIESTER_AV", "Altersvorsorge (Riester)", TaxItemDirection.EXPENSE, TaxAnlageCode.AV, List.of(
					sub("RIESTER_BEITRAG", "Riester-Beiträge (Anlage AV)"))),
			group("VERMIETUNG_WK", "Vermietung & Verpachtung (Werbungskosten)", TaxItemDirection.EXPENSE, TaxAnlageCode.V, List.of(
					sub("SCHULDZINSEN", "Schuldzinsen"),
					sub("AFA_ABSCHREIBUNG", "AfA / Abschreibung"),
					sub("ERHALTUNGSAUFWAND", "Erhaltungsaufwand & Reparaturen"),
					sub("GRUNDSTEUER_NK", "Grundsteuer & Nebenkosten"))),
			group("KINDER_KOSTEN", "Kinderbetreuung & Schulgeld", TaxItemDirection.EXPENSE, TaxAnlageCode.KIND, List.of(
					sub("KINDERBETREUUNG", "Kinderbetreuungskosten"),
					sub("SCHULGELD", "Schulgeld"))),
			group("UNTERHALT", "Unterhalt (§ 33a EStG)", TaxItemDirection.EXPENSE, TaxAnlageCode.UNTERHALT, List.of(
					sub("UNTERHALT_BEDUERFTIGE", "Unterhaltsleistungen an Bedürftige"))),
			group("AGB", "Außergewöhnliche Belastungen (§ 33 EStG)", TaxItemDirection.EXPENSE, TaxAnlageCode.AGB, List.of(
					sub("KRANKHEITSKOSTEN", "Krankheitskosten (Zahnarzt, Brille, Medikamente)"),
					sub("PFLEGEKOSTEN", "Pflegekosten"),
					sub("BEHINDERUNG", "Behinderungsbedingte Kosten"),
					sub("BESTATTUNGSKOSTEN", "Bestattungskosten"))),

			// ================= INCOME =================
			group("EINKUENFTE_N", "Nichtselbständige Arbeit (Anlage N)", TaxItemDirection.INCOME, TaxAnlageCode.N, List.of(
					sub("BRUTTOARBEITSLOHN", "Bruttoarbeitslohn (Monatsgehalt)"),
					sub("SONDERZAHLUNG_N", "Sonderzahlung / Weihnachtsgeld"),
					sub("LOHNSTEUERBESCHEINIGUNG", "Jahres-Lohnsteuerbescheinigung (Brutto)"))),
			group("EINKUENFTE_R", "Renteneinkünfte (Anlage R)", TaxItemDirection.INCOME, TaxAnlageCode.R, List.of(
					sub("GESETZLICHE_RENTE", "Gesetzliche Rente (GRV — Besteuerungsanteil)"),
					sub("BASISRENTE_RUERUP", "Basisrente / Rürup-Rente (Besteuerungsanteil)"),
					sub("PRIVATE_RENTE", "Privatrente (Ertragsanteil)"),
					sub("RIESTER_RENTE", "Riester-Rente (100% steuerpflichtig)"),
					sub("BETRIEBSRENTE", "Betriebsrente (100% steuerpflichtig)"))),
			group("EINKUENFTE_KAP", "Kapitalerträge (Anlage KAP)", TaxItemDirection.INCOME, TaxAnlageCode.KAP, List.of(
					sub("ZINSEN", "Zinsen (Tagesgeld / Festgeld)"),
					sub("DIVIDENDEN", "Dividenden"),
					sub("KURSGEWINNE_ETF", "Kursgewinne / Aktien & ETFs"),
					sub("SONSTIGE_KAP", "Sonstige Kapitalerträge"))),
			group("EINKUENFTE_V", "Vermietung & Verpachtung (Anlage V)", TaxItemDirection.INCOME, TaxAnlageCode.V, List.of(
					sub("MIETEINNAHMEN", "Mieteinnahmen (Kaltmiete)"),
					sub("NEBENKOSTEN_EINNAHMEN", "Nebenkostenvorauszahlungen"))));

	private TaxCategoryCatalog() {
	}

	public static List<TaxCategoryGroup> allGroups() {
		return GROUPS;
	}

	public static List<TaxCategoryGroup> groupsForDirection(TaxItemDirection direction) {
		return GROUPS.stream().filter(g -> g.direction() == direction).toList();
	}

	public static List<TaxSubcategory> allSubcategories() {
		return GROUPS.stream().flatMap(g -> g.subcategories().stream()).toList();
	}

	public static Optional<TaxSubcategory> findSubcategory(String subcategoryCode) {
		return GROUPS.stream()
				.flatMap(g -> g.subcategories().stream())
				.filter(s -> s.code().equalsIgnoreCase(subcategoryCode))
				.findFirst();
	}

	public static Optional<TaxCategoryGroup> findGroup(String categoryCode) {
		return GROUPS.stream()
				.filter(g -> g.code().equalsIgnoreCase(categoryCode))
				.findFirst();
	}

	private record SubDef(String code, String label) {
	}

	private static SubDef sub(String code, String label) {
		return new SubDef(code, label);
	}

	private static TaxCategoryGroup group(String code, String label, TaxItemDirection dir,
			TaxAnlageCode anlage, List<SubDef> subs) {
		List<TaxSubcategory> mapped = subs.stream()
				.map(s -> new TaxSubcategory(s.code(), s.label(), code, label, dir, anlage))
				.toList();
		return new TaxCategoryGroup(code, label, dir, anlage, mapped);
	}
}
