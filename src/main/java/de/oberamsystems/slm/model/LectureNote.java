package de.oberamsystems.slm.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import de.oberamsystems.slm.config.TimeZoneConfig;
import jakarta.persistence.*;

@Entity
@Table(name = "lecture_note")
public class LectureNote {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@ManyToOne
	@JoinColumn(name = "course_id", nullable = false)
	private Course course;

	@OneToOne(optional = true)
	@JoinColumn(name = "lecture_session_id")
	private @Nullable LectureSession lectureSession;

	@Column(name = "title", nullable = false, columnDefinition = "TEXT")
	private String title;

	@Column(name = "lecture_number")
	private @Nullable Integer lectureNumber;

	@Column(name = "lecture_date")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate lectureDate;

	@Column(name = "content_markdown", columnDefinition = "TEXT")
	private @Nullable String contentMarkdown;

	@Column(name = "key_concepts", columnDefinition = "TEXT")
	private @Nullable String keyConcepts;

	@Column(name = "summary", columnDefinition = "TEXT")
	private @Nullable String summary;

	@Column(name = "has_homework")
	private Boolean hasHomework = false;

	@Column(name = "homework_todo", columnDefinition = "TEXT")
	private @Nullable String homeworkTodo;

	@Column(name = "exam_relevance_rating")
	private @Nullable Integer examRelevanceRating;

	@Column(name = "created_at", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime createdAt;

	@Column(name = "last_updated", columnDefinition = "TIMESTAMPTZ")
	private @Nullable OffsetDateTime lastUpdated;

	public LectureNote() {
	}

	public LectureNote(Course course, String title, @Nullable Integer lectureNumber, @Nullable LocalDate lectureDate, @Nullable String contentMarkdown) {
		this.course = course;
		this.title = title;
		this.lectureNumber = lectureNumber;
		this.lectureDate = lectureDate;
		this.contentMarkdown = contentMarkdown;
	}

	@PrePersist
	public void prePersist() {
		this.createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		if (this.hasHomework == null) {
			this.hasHomework = false;
		}
	}

	@PreUpdate
	public void preUpdate() {
		this.lastUpdated = OffsetDateTime.now(TimeZoneConfig.getZoneId());
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public Course getCourse() {
		return course;
	}

	public void setCourse(Course course) {
		this.course = course;
	}

	public @Nullable LectureSession getLectureSession() {
		return lectureSession;
	}

	public void setLectureSession(@Nullable LectureSession lectureSession) {
		this.lectureSession = lectureSession;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public @Nullable Integer getLectureNumber() {
		return lectureNumber;
	}

	public void setLectureNumber(@Nullable Integer lectureNumber) {
		this.lectureNumber = lectureNumber;
	}

	public @Nullable LocalDate getLectureDate() {
		return lectureDate;
	}

	public void setLectureDate(@Nullable LocalDate lectureDate) {
		this.lectureDate = lectureDate;
	}

	public @Nullable String getContentMarkdown() {
		return contentMarkdown;
	}

	public void setContentMarkdown(@Nullable String contentMarkdown) {
		this.contentMarkdown = contentMarkdown;
	}

	public @Nullable String getKeyConcepts() {
		return keyConcepts;
	}

	public void setKeyConcepts(@Nullable String keyConcepts) {
		this.keyConcepts = keyConcepts;
	}

	public @Nullable String getSummary() {
		return summary;
	}

	public void setSummary(@Nullable String summary) {
		this.summary = summary;
	}

	public Boolean getHasHomework() {
		return hasHomework;
	}

	public void setHasHomework(Boolean hasHomework) {
		this.hasHomework = hasHomework;
	}

	public @Nullable String getHomeworkTodo() {
		return homeworkTodo;
	}

	public void setHomeworkTodo(@Nullable String homeworkTodo) {
		this.homeworkTodo = homeworkTodo;
	}

	public @Nullable Integer getExamRelevanceRating() {
		return examRelevanceRating;
	}

	public void setExamRelevanceRating(@Nullable Integer examRelevanceRating) {
		this.examRelevanceRating = examRelevanceRating;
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

	@Override
	public String toString() {
		return String.format("LectureNote [id=%s, course=%s, lectureNumber=%s, title=%s]",
				id, course, lectureNumber, title);
	}
}
