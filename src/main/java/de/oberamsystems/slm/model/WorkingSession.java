package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "working_session")
@DiscriminatorValue("WORKING")
public class WorkingSession extends Session {

	@ManyToOne
	@JoinColumn(name = "working_contract_id", referencedColumnName = "id", nullable = false)
	private @Nullable WorkingContract workingContract;

	@ManyToOne
	@JoinColumn(name = "salary_period_id", referencedColumnName = "id", nullable = false)
	private @Nullable SalaryPeriod salaryPeriod;

	@Column(name = "project", columnDefinition = "TEXT")
	private @Nullable String project;

	@Column(name = "task_category", columnDefinition = "TEXT")
	private @Nullable String taskCategory;

	public WorkingSession() {
		super();
	}

	public WorkingSession(@Nullable WorkingContract workingContract, @Nullable SalaryPeriod salaryPeriod,
			@Nullable String project, @Nullable String taskCategory) {
		super();
		this.workingContract = workingContract;
		this.salaryPeriod = salaryPeriod;
		this.project = project;
		this.taskCategory = taskCategory;
	}

	public @Nullable WorkingContract getWorkingContract() {
		return workingContract;
	}

	public void setWorkingContract(@Nullable WorkingContract workingContract) {
		this.workingContract = workingContract;
	}

	public @Nullable SalaryPeriod getSalaryPeriod() {
		return salaryPeriod;
	}

	public void setSalaryPeriod(@Nullable SalaryPeriod salaryPeriod) {
		this.salaryPeriod = salaryPeriod;
	}

	public @Nullable String getProject() {
		return project;
	}

	public void setProject(@Nullable String project) {
		this.project = project;
	}

	public @Nullable String getTaskCategory() {
		return taskCategory;
	}

	public void setTaskCategory(@Nullable String taskCategory) {
		this.taskCategory = taskCategory;
	}

	@Override
	public String toString() {
		return String.format(
				"WorkingSession [id=%s, workingContract=%s, salaryPeriod=%s, project=%s, taskCategory=%s, session=%s]",
				getId(), workingContract != null ? workingContract.getId() : null,
				salaryPeriod != null ? salaryPeriod.getId() : null, project, taskCategory, super.toString());
	}
}
