package de.oberamsystems.slm.model;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "tax_year_parameters")
public class TaxYearParameters {

	@Id
	@Column(name = "tax_year")
	private Integer taxYear = 2026;

	@Column(name = "grundfreibetrag", nullable = false, precision = 12, scale = 2)
	private BigDecimal grundfreibetrag = new BigDecimal("12348.00");

	@Column(name = "zone2_limit", nullable = false, precision = 12, scale = 2)
	private BigDecimal zone2Limit = new BigDecimal("17799.00");

	@Column(name = "zone3_limit", nullable = false, precision = 12, scale = 2)
	private BigDecimal zone3Limit = new BigDecimal("69878.00");

	@Column(name = "zone4_limit", nullable = false, precision = 12, scale = 2)
	private BigDecimal zone4Limit = new BigDecimal("277825.00");

	@Column(name = "werbungskostenpauschale", nullable = false, precision = 10, scale = 2)
	private BigDecimal werbungskostenpauschale = new BigDecimal("1230.00");

	@Column(name = "sonderausgabenpauschale", nullable = false, precision = 10, scale = 2)
	private BigDecimal sonderausgabenpauschale = new BigDecimal("36.00");

	@Column(name = "soli_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal soliRatePct = new BigDecimal("5.50");

	@Column(name = "soli_freigrenze_single", nullable = false, precision = 12, scale = 2)
	private BigDecimal soliFreigrenzeSingle = new BigDecimal("20350.00");

	@Column(name = "kist_rate_low_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal kistRateLowPct = new BigDecimal("8.00");

	@Column(name = "kist_rate_high_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal kistRateHighPct = new BigDecimal("9.00");

	@Column(name = "minijob_limit_monthly", nullable = false, precision = 10, scale = 2)
	private BigDecimal minijobLimitMonthly = new BigDecimal("603.00");

	@Column(name = "midijob_limit_monthly", nullable = false, precision = 10, scale = 2)
	private BigDecimal midijobLimitMonthly = new BigDecimal("2000.00");

	@Column(name = "midijob_factor_f", nullable = false, precision = 6, scale = 4)
	private BigDecimal midijobFactorF = new BigDecimal("0.6619");

	@Column(name = "bbg_kv_pv_monthly", nullable = false, precision = 10, scale = 2)
	private BigDecimal bbgKvPvMonthly = new BigDecimal("5812.50");

	@Column(name = "bbg_rv_av_monthly", nullable = false, precision = 10, scale = 2)
	private BigDecimal bbgRvAvMonthly = new BigDecimal("8450.00");

	@Column(name = "rv_total_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal rvTotalRatePct = new BigDecimal("18.60");

	@Column(name = "rv_minijob_employee_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal rvMinijobEmployeeRatePct = new BigDecimal("3.60");

	@Column(name = "av_total_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal avTotalRatePct = new BigDecimal("2.60");

	@Column(name = "gkv_base_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal gkvBaseRatePct = new BigDecimal("14.60");

	@Column(name = "gpv_base_rate_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal gpvBaseRatePct = new BigDecimal("3.60");

	@Column(name = "gpv_childless_surcharge_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal gpvChildlessSurchargePct = new BigDecimal("0.60");

	@Column(name = "gpv_child_discount_pct", nullable = false, precision = 5, scale = 2)
	private BigDecimal gpvChildDiscountPct = new BigDecimal("0.25");

	public TaxYearParameters() {
	}

	public static TaxYearParameters defaultsForYear(int year) {
		TaxYearParameters p = new TaxYearParameters();
		p.setTaxYear(year);
		if (year <= 2025) {
			p.setGrundfreibetrag(new BigDecimal("12096.00"));
			p.setZone2Limit(new BigDecimal("17443.00"));
			p.setZone3Limit(new BigDecimal("68480.00"));
			p.setSoliFreigrenzeSingle(new BigDecimal("19950.00"));
			p.setMinijobLimitMonthly(new BigDecimal("556.00"));
			p.setBbgKvPvMonthly(new BigDecimal("5512.50"));
			p.setBbgRvAvMonthly(new BigDecimal("8050.00"));
		} else if (year >= 2027) {
			p.setGrundfreibetrag(new BigDecimal("12600.00"));
			p.setZone2Limit(new BigDecimal("18150.00"));
			p.setZone3Limit(new BigDecimal("71200.00"));
			p.setSoliFreigrenzeSingle(new BigDecimal("20750.00"));
			p.setMinijobLimitMonthly(new BigDecimal("603.00"));
			p.setBbgKvPvMonthly(new BigDecimal("6000.00"));
			p.setBbgRvAvMonthly(new BigDecimal("8750.00"));
		}
		return p;
	}

	public Integer getTaxYear() { return taxYear; }
	public void setTaxYear(Integer taxYear) { this.taxYear = taxYear; }

	public BigDecimal getGrundfreibetrag() { return grundfreibetrag; }
	public void setGrundfreibetrag(BigDecimal grundfreibetrag) { this.grundfreibetrag = grundfreibetrag; }

	public BigDecimal getZone2Limit() { return zone2Limit; }
	public void setZone2Limit(BigDecimal zone2Limit) { this.zone2Limit = zone2Limit; }

	public BigDecimal getZone3Limit() { return zone3Limit; }
	public void setZone3Limit(BigDecimal zone3Limit) { this.zone3Limit = zone3Limit; }

	public BigDecimal getZone4Limit() { return zone4Limit; }
	public void setZone4Limit(BigDecimal zone4Limit) { this.zone4Limit = zone4Limit; }

	public BigDecimal getWerbungskostenpauschale() { return werbungskostenpauschale; }
	public void setWerbungskostenpauschale(BigDecimal werbungskostenpauschale) { this.werbungskostenpauschale = werbungskostenpauschale; }

	public BigDecimal getSonderausgabenpauschale() { return sonderausgabenpauschale; }
	public void setSonderausgabenpauschale(BigDecimal sonderausgabenpauschale) { this.sonderausgabenpauschale = sonderausgabenpauschale; }

	public BigDecimal getSoliRatePct() { return soliRatePct; }
	public void setSoliRatePct(BigDecimal soliRatePct) { this.soliRatePct = soliRatePct; }

	public BigDecimal getSoliFreigrenzeSingle() { return soliFreigrenzeSingle; }
	public void setSoliFreigrenzeSingle(BigDecimal soliFreigrenzeSingle) { this.soliFreigrenzeSingle = soliFreigrenzeSingle; }

	public BigDecimal getKistRateLowPct() { return kistRateLowPct; }
	public void setKistRateLowPct(BigDecimal kistRateLowPct) { this.kistRateLowPct = kistRateLowPct; }

	public BigDecimal getKistRateHighPct() { return kistRateHighPct; }
	public void setKistRateHighPct(BigDecimal kistRateHighPct) { this.kistRateHighPct = kistRateHighPct; }

	public BigDecimal getMinijobLimitMonthly() { return minijobLimitMonthly; }
	public void setMinijobLimitMonthly(BigDecimal minijobLimitMonthly) { this.minijobLimitMonthly = minijobLimitMonthly; }

	public BigDecimal getMidijobLimitMonthly() { return midijobLimitMonthly; }
	public void setMidijobLimitMonthly(BigDecimal midijobLimitMonthly) { this.midijobLimitMonthly = midijobLimitMonthly; }

	public BigDecimal getMidijobFactorF() { return midijobFactorF; }
	public void setMidijobFactorF(BigDecimal midijobFactorF) { this.midijobFactorF = midijobFactorF; }

	public BigDecimal getBbgKvPvMonthly() { return bbgKvPvMonthly; }
	public void setBbgKvPvMonthly(BigDecimal bbgKvPvMonthly) { this.bbgKvPvMonthly = bbgKvPvMonthly; }

	public BigDecimal getBbgRvAvMonthly() { return bbgRvAvMonthly; }
	public void setBbgRvAvMonthly(BigDecimal bbgRvAvMonthly) { this.bbgRvAvMonthly = bbgRvAvMonthly; }

	public BigDecimal getRvTotalRatePct() { return rvTotalRatePct; }
	public void setRvTotalRatePct(BigDecimal rvTotalRatePct) { this.rvTotalRatePct = rvTotalRatePct; }

	public BigDecimal getRvMinijobEmployeeRatePct() { return rvMinijobEmployeeRatePct; }
	public void setRvMinijobEmployeeRatePct(BigDecimal rvMinijobEmployeeRatePct) { this.rvMinijobEmployeeRatePct = rvMinijobEmployeeRatePct; }

	public BigDecimal getAvTotalRatePct() { return avTotalRatePct; }
	public void setAvTotalRatePct(BigDecimal avTotalRatePct) { this.avTotalRatePct = avTotalRatePct; }

	public BigDecimal getGkvBaseRatePct() { return gkvBaseRatePct; }
	public void setGkvBaseRatePct(BigDecimal gkvBaseRatePct) { this.gkvBaseRatePct = gkvBaseRatePct; }

	public BigDecimal getGpvBaseRatePct() { return gpvBaseRatePct; }
	public void setGpvBaseRatePct(BigDecimal gpvBaseRatePct) { this.gpvBaseRatePct = gpvBaseRatePct; }

	public BigDecimal getGpvChildlessSurchargePct() { return gpvChildlessSurchargePct; }
	public void setGpvChildlessSurchargePct(BigDecimal gpvChildlessSurchargePct) { this.gpvChildlessSurchargePct = gpvChildlessSurchargePct; }

	public BigDecimal getGpvChildDiscountPct() { return gpvChildDiscountPct; }
	public void setGpvChildDiscountPct(BigDecimal gpvChildDiscountPct) { this.gpvChildDiscountPct = gpvChildDiscountPct; }
}
