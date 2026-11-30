package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
@Table(name = "habit_entry")
public class HabitEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	@ManyToOne
	@JoinColumn(name="habit", referencedColumnName = "id")
	private Habit habit;
	@Column(name = "last_done", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime lastDone;

	public HabitEntry() {
	}	

	public HabitEntry(@Nullable Long id, Habit habit, OffsetDateTime lastDone) {
		this.id = id;
		this.habit = habit;
		this.lastDone = lastDone;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	public Habit getHabit() {
		return habit;
	}

	public void setHabit(Habit habit) {
		this.habit = habit;
	}

	public OffsetDateTime getLastDone() {
		return lastDone;
	}

	public void setLastDone(OffsetDateTime lastDone) {
		this.lastDone = lastDone;
	}
}
