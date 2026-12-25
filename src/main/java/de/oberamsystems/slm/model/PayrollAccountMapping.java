package de.oberamsystems.slm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "payroll_account_mapping")
public class PayrollAccountMapping {

	@Id
	@Column(name = "component_key", nullable = false, columnDefinition = "TEXT")
	private String componentKey = "";

	@Column(name = "account_full_name", nullable = false, columnDefinition = "TEXT")
	private String accountFullName = "";

	public PayrollAccountMapping() {
	}

	public PayrollAccountMapping(String componentKey, String accountFullName) {
		this.componentKey = componentKey;
		this.accountFullName = accountFullName;
	}

	public String getComponentKey() {
		return componentKey;
	}

	public void setComponentKey(String componentKey) {
		this.componentKey = componentKey;
	}

	public String getAccountFullName() {
		return accountFullName;
	}

	public void setAccountFullName(String accountFullName) {
		this.accountFullName = accountFullName;
	}
}
