package de.oberamsystems.slm.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.*;

@Entity
@Table(name = "course")
public class Course {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title;

	@Column(name = "code", columnDefinition = "TEXT")
	private String code;

	@Column(name = "semester", columnDefinition = "TEXT")
	private String semester;

	@Column(name = "ects_credits", precision = 3, scale = 1)
	private @Nullable BigDecimal ectsCredits;

	@ManyToOne
	@JoinColumn(name = "lecturer_id")
	private @Nullable Human lecturer;

	@Column(name = "default_room", columnDefinition = "TEXT")
	private @Nullable String defaultRoom;

	@Column(name = "meeting_link", columnDefinition = "TEXT")
	private @Nullable String meetingLink;

	@Column(name = "syllabus", columnDefinition = "TEXT")
	private @Nullable String syllabus;

	@Column(name = "exam_date", columnDefinition = "TIMESTAMPTZ")
	@DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
	private @Nullable OffsetDateTime examDate;

	@Column(name = "exam_location", columnDefinition = "TEXT")
	private @Nullable String examLocation;

	@Column(name = "grade", precision = 3, scale = 2)
	private @Nullable BigDecimal grade;

	@Column(name = "exam_passed")
	private @Nullable Boolean examPassed;

	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	@Column(name = "status")
	private StatusEnum status = StatusEnum.IN_PROGRESS;

	@Column(name = "created_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime createdAt;

	@Column(name = "last_updated", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime lastUpdated;

	public Course() {
	}

	public Course(String title, String code, String semester, @Nullable BigDecimal ectsCredits, @Nullable Human lecturer) {
		this.title = title;
		this.code = code;
		this.semester = semester;
		this.ectsCredits = ectsCredits;
		this.lecturer = lecturer;
	}

	@PrePersist
	public void prePersist() {
		this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		if (this.status == null) {
			this.status = StatusEnum.IN_PROGRESS;
		}
	}

	@PreUpdate
	public void preUpdate() {
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getCode() {
		return code;
	}

	public void setCode(String code) {
		this.code = code;
	}

	public String getSemester() {
		return semester;
	}

	public void setSemester(String semester) {
		this.semester = semester;
	}

	public @Nullable BigDecimal getEctsCredits() {
		return ectsCredits;
	}

	public void setEctsCredits(@Nullable BigDecimal ectsCredits) {
		this.ectsCredits = ectsCredits;
	}

	public @Nullable Human getLecturer() {
		return lecturer;
	}

	public void setLecturer(@Nullable Human lecturer) {
		this.lecturer = lecturer;
	}

	public @Nullable String getDefaultRoom() {
		return defaultRoom;
	}

	public void setDefaultRoom(@Nullable String defaultRoom) {
		this.defaultRoom = defaultRoom;
	}

	public @Nullable String getMeetingLink() {
		return meetingLink;
	}

	public void setMeetingLink(@Nullable String meetingLink) {
		this.meetingLink = meetingLink;
	}

	public @Nullable String getSyllabus() {
		return syllabus;
	}

	public void setSyllabus(@Nullable String syllabus) {
		this.syllabus = syllabus;
	}

	public @Nullable OffsetDateTime getExamDate() {
		return examDate;
	}

	public void setExamDate(@Nullable OffsetDateTime examDate) {
		this.examDate = examDate;
	}

	public @Nullable String getExamLocation() {
		return examLocation;
	}

	public void setExamLocation(@Nullable String examLocation) {
		this.examLocation = examLocation;
	}

	public @Nullable BigDecimal getGrade() {
		return grade;
	}

	public void setGrade(@Nullable BigDecimal grade) {
		this.grade = grade;
	}

	public @Nullable Boolean getExamPassed() {
		return examPassed;
	}

	public void setExamPassed(@Nullable Boolean examPassed) {
		this.examPassed = examPassed;
	}

	public StatusEnum getStatus() {
		return status;
	}

	public void setStatus(StatusEnum status) {
		this.status = status;
	}

	public @Nullable OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(@Nullable OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public @Nullable OffsetDateTime getLastUpdated() {
		return lastUpdated;
	}

	public void setLastUpdated(@Nullable OffsetDateTime lastUpdated) {
		this.lastUpdated = lastUpdated;
	}

	public @Nullable BigDecimal getTargetWorkloadHours() {
		return ectsCredits != null ? ectsCredits.multiply(BigDecimal.valueOf(30)) : null;
	}

	public boolean isNonAcademicCourse() {
		if (semester == null) return false;
		String upper = semester.trim().toUpperCase(Locale.ROOT);
		return upper.equals("OTHER") || upper.equals("MOOC") || upper.equals("VHS") || upper.startsWith("COURSERA") || upper.startsWith("EDX");
	}

	@Override
	public String toString() {
		return String.format("Course [id=%s, title=%s, code=%s, semester=%s, ectsCredits=%s]",
				id, title, code, semester, ectsCredits);
	}
}
