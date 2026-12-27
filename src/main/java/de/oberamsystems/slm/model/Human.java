package de.oberamsystems.slm.model;

import java.time.LocalDate;

import org.hibernate.annotations.Formula;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.persistence.*;

@Entity
public class Human {
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String firstname;
	private String lastname;
	@Column(name = "birthday", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private LocalDate birthday;
	
	@Column(name = "death_date", columnDefinition = "DATE")
	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private @Nullable LocalDate deathDate;
	
	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	private HumanCategory category;
	
	@Formula(value = "date_part('year', age(birthday))")
	private int age;
	
	@Formula(value = "CASE WHEN death_date IS NOT NULL THEN TRUE ELSE FALSE END")
	private @Nullable Boolean deceased;
	
	@Formula(value = "CASE WHEN death_date IS NOT NULL THEN date_part('year', age(death_date, birthday)) ELSE NULL END")
	private @Nullable Integer ageAtDeath;
	
	@Formula(value = "CASE WHEN extract(day FROM this_years_birthday(birthday) - now()) <= 0 THEN extract(day FROM this_years_birthday(birthday) - now()) + 365 ELSE extract(day FROM this_years_birthday(birthday) - now()) END")
	private int daysUntilBirthday;
	
	@OneToMany(mappedBy = "human", cascade = CascadeType.ALL, orphanRemoval = true)
	private java.util.List<HumanEvent> events = new java.util.ArrayList<>();
	
	public Human() {
	}

	public Human(@Nullable Long id, String firstname, String lastname, LocalDate birthday, HumanCategory category) {
		super();
		this.id = id;
		this.firstname = firstname;
		this.lastname = lastname;
		this.birthday = birthday;
		this.category = category;
	}
	
	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}

	public String getFirstname() {
		return firstname;
	}

	public void setFirstname(String firstname) {
		this.firstname = firstname;
	}

	public String getLastname() {
		return lastname;
	}

	public void setLastname(String lastname) {
		this.lastname = lastname;
	}

	public String getFullName() {
		String fn = firstname != null ? firstname : "";
		String ln = lastname != null ? lastname : "";
		String full = (fn + " " + ln).trim();
		return full.isEmpty() ? "Unknown Contact" : full;
	}

	public String getName() {
		return getFullName();
	}

	public LocalDate getBirthday() {
		return birthday;
	}

	public void setBirthday(LocalDate birthday) {
		this.birthday = birthday;
	}

	public @Nullable LocalDate getDeathDate() {
		return deathDate;
	}

	public void setDeathDate(@Nullable LocalDate deathDate) {
		this.deathDate = deathDate;
	}

	public @Nullable Boolean getDeceased() {
		return deceased != null ? deceased : (deathDate != null);
	}

	public boolean isDeceased() {
		return deceased != null ? deceased : (deathDate != null);
	}

	public @Nullable Integer getAgeAtDeath() {
		return ageAtDeath;
	}

	public void setAgeAtDeath(@Nullable Integer ageAtDeath) {
		this.ageAtDeath = ageAtDeath;
	}

	public void setDeceased(@Nullable Boolean deceased) {
		this.deceased = deceased;
	}

	public int getAge() {
		return age;
	}

	public int getDaysUntilBirthday() {
		return daysUntilBirthday;
	}

	public HumanCategory getCategory() {
		return category;
	}

	public void setCategory(HumanCategory category) {
		this.category = category;
	}

	public java.util.List<HumanEvent> getEvents() {
		return events;
	}

	public void setEvents(java.util.List<HumanEvent> events) {
		this.events = events;
	}
}
