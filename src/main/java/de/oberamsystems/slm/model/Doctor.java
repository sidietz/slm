package de.oberamsystems.slm.model;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.*;

@Entity
public class Doctor {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private @Nullable Long id;
	private String firstname;
	private String lastname;
	@ManyToOne
	@JoinColumn(name = "speciality", referencedColumnName = "id")
	private Speciality speciality;
	private String place;
	private String city;
	private String plz;
	@ManyToOne
	@JoinColumn(name = "point_id", referencedColumnName = "id")
	private @Nullable Point point;
	@ManyToOne
	@JoinColumn(name = "base_point_id", referencedColumnName = "id")
	private @Nullable Point basePoint;
	private @Nullable Double airDistance;
	
	public Doctor() {
	}
	
	public Doctor(@Nullable Long id, String firstname, String lastname, Speciality speciality, String place, String city,
			String plz, @Nullable Double airDistance) {
		super();
		this.id = id;
		this.firstname = firstname;
		this.lastname = lastname;
		this.speciality = speciality;
		this.place = place;
		this.city = city;
		this.plz = plz;
		this.airDistance = airDistance;
	}

	public Doctor(@Nullable Long id, String firstname, String lastname, Speciality speciality, String place, String city,
			String plz, @Nullable Point point, @Nullable Point basePoint, @Nullable Double airDistance) {
		super();
		this.id = id;
		this.firstname = firstname;
		this.lastname = lastname;
		this.speciality = speciality;
		this.place = place;
		this.city = city;
		this.plz = plz;
		this.point = point;
		this.basePoint = basePoint;
		this.airDistance = airDistance;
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

	public Speciality getSpeciality() {
		return speciality;
	}

	public void setSpeciality(Speciality speciality) {
		this.speciality = speciality;
	}

	public String getPlace() {
		return place;
	}

	public void setPlace(String place) {
		this.place = place;
	}

	public String getCity() {
		return city;
	}

	public void setCity(String city) {
		this.city = city;
	}

	public String getPlz() {
		return plz;
	}

	public void setPlz(String plz) {
		this.plz = plz;
	}

	public @Nullable Point getPoint() {
		return point;
	}

	public void setPoint(@Nullable Point point) {
		this.point = point;
	}

	public @Nullable Point getBasePoint() {
		return basePoint;
	}

	public void setBasePoint(@Nullable Point basePoint) {
		this.basePoint = basePoint;
	}

	public @Nullable Double getAirDistance() {
		return airDistance;
	}

	public void setAirDistance(@Nullable Double airDistance) {
		this.airDistance = airDistance;
	}

	public @Nullable Long getId() {
		return id;
	}

	public void setId(@Nullable Long id) {
		this.id = id;
	}
}
