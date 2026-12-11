package de.oberamsystems.slm.model;

import java.math.BigDecimal;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "working_session")
@DiscriminatorValue("WORKING")
public class WorkingSession extends Session {

	@ManyToOne
	@JoinColumn(name = "employer_id", referencedColumnName = "id")
	private @Nullable Employer employer;

	@Column(name = "project", columnDefinition = "TEXT")
	private @Nullable String project;

	@Column(name = "billable")
	private @Nullable Boolean billable = true;

	@Column(name = "hourly_rate")
	private @Nullable BigDecimal hourlyRate;

	@Column(name = "task_category", columnDefinition = "TEXT")
	private @Nullable String taskCategory;

	public WorkingSession() {
		super();
	}

	public WorkingSession(@Nullable Employer employer, @Nullable String project, @Nullable Boolean billable,
			@Nullable BigDecimal hourlyRate, @Nullable String taskCategory) {
		super();
		this.employer = employer;
		this.project = project;
		this.billable = billable;
		this.hourlyRate = hourlyRate;
		this.taskCategory = taskCategory;
	}

	public @Nullable Employer getEmployer() {
		return employer;
	}

	public void setEmployer(@Nullable Employer employer) {
		this.employer = employer;
	}

	public @Nullable String getProject() {
		return project;
	}

	public void setProject(@Nullable String project) {
		this.project = project;
	}

	public @Nullable Boolean getBillable() {
		return billable;
	}

	public void setBillable(@Nullable Boolean billable) {
		this.billable = billable;
	}

	public @Nullable BigDecimal getHourlyRate() {
		return hourlyRate;
	}

	public void setHourlyRate(@Nullable BigDecimal hourlyRate) {
		this.hourlyRate = hourlyRate;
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
				"WorkingSession [id=%s, employer=%s, project=%s, billable=%s, hourlyRate=%s, taskCategory=%s, session=%s]",
				getId(), employer, project, billable, hourlyRate, taskCategory, super.toString());
	}
}
