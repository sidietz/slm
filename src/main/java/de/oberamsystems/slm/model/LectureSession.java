package de.oberamsystems.slm.model;

import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import jakarta.persistence.*;

@Entity
@Table(name = "lecture_session")
@DiscriminatorValue("LECTURE")
public class LectureSession extends Session {

	@ManyToOne
	@JoinColumn(name = "course_id")
	private @Nullable Course course;

	@Column(name = "lecture_number")
	private @Nullable Integer lectureNumber;

	@Column(name = "topic", columnDefinition = "TEXT")
	private @Nullable String topic;

	@Column(name = "room", columnDefinition = "TEXT")
	private @Nullable String room;

	@Column(name = "recording_url", columnDefinition = "TEXT")
	private @Nullable String recordingUrl;

	@Column(name = "slides_url", columnDefinition = "TEXT")
	private @Nullable String slidesUrl;

	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	@Column(name = "activity_type", nullable = false)
	private LectureActivityType activityType = LectureActivityType.LECTURE;

	public LectureSession() {
		super();
	}

	public LectureSession(@Nullable Course course, @Nullable Integer lectureNumber, @Nullable String topic, @Nullable String room) {
		this(course, lectureNumber, topic, room, LectureActivityType.LECTURE);
	}

	public LectureSession(@Nullable Course course, @Nullable Integer lectureNumber, @Nullable String topic, @Nullable String room, @Nullable LectureActivityType activityType) {
		super();
		this.course = course;
		this.lectureNumber = lectureNumber;
		this.topic = topic;
		this.room = room;
		this.activityType = activityType != null ? activityType : LectureActivityType.LECTURE;
	}

	public @Nullable Course getCourse() {
		return course;
	}

	public void setCourse(@Nullable Course course) {
		this.course = course;
	}

	public @Nullable Integer getLectureNumber() {
		return lectureNumber;
	}

	public void setLectureNumber(@Nullable Integer lectureNumber) {
		this.lectureNumber = lectureNumber;
	}

	public @Nullable String getTopic() {
		return topic;
	}

	public void setTopic(@Nullable String topic) {
		this.topic = topic;
	}

	public @Nullable String getRoom() {
		return room;
	}

	public void setRoom(@Nullable String room) {
		this.room = room;
	}

	public @Nullable String getRecordingUrl() {
		return recordingUrl;
	}

	public void setRecordingUrl(@Nullable String recordingUrl) {
		this.recordingUrl = recordingUrl;
	}

	public @Nullable String getSlidesUrl() {
		return slidesUrl;
	}

	public void setSlidesUrl(@Nullable String slidesUrl) {
		this.slidesUrl = slidesUrl;
	}

	public LectureActivityType getActivityType() {
		return activityType;
	}

	public void setActivityType(LectureActivityType activityType) {
		this.activityType = activityType != null ? activityType : LectureActivityType.LECTURE;
	}

	@Override
	public String toString() {
		return String.format("LectureSession [id=%s, course=%s, lectureNumber=%s, topic=%s, activityType=%s, session=%s]",
				getId(), course, lectureNumber, topic, activityType, super.toString());
	}
}
