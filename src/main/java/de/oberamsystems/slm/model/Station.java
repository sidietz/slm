package de.oberamsystems.slm.model;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.config.TimeZoneConfig;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.UuidGenerator.Style;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "station")
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "station_type", discriminatorType = DiscriminatorType.STRING)
public abstract class Station {

	@Id
	@GeneratedValue
	@UuidGenerator(style = Style.VERSION_7)
	@Column(name = "id", columnDefinition = "uuid")
	private @Nullable UUID id;

	@Column(name = "name", nullable = false, columnDefinition = "TEXT")
	private String name;

	@Column(name = "brand", columnDefinition = "TEXT")
	private @Nullable String brand;

	@Enumerated(EnumType.STRING)
	@JdbcType(value = PostgreSQLEnumJdbcType.class)
	@Column(name = "station_type", insertable = false, updatable = false)
	private StationType stationType;

	@Column(name = "street", columnDefinition = "TEXT")
	private @Nullable String street;

	@Column(name = "house_number", columnDefinition = "TEXT")
	private @Nullable String houseNumber;

	@Column(name = "postal_code", columnDefinition = "TEXT")
	private @Nullable String postalCode;

	@Column(name = "city", columnDefinition = "TEXT")
	private @Nullable String city;

	@Column(name = "country", length = 2)
	private @Nullable String country;

	@Column(name = "latitude")
	private @Nullable Double latitude;

	@Column(name = "longitude")
	private @Nullable Double longitude;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "point_id")
	private @Nullable Point point;

	@Column(name = "note", columnDefinition = "TEXT")
	private @Nullable String note;

	@Column(name = "created_at", columnDefinition = "TIMESTAMPTZ")
	private OffsetDateTime createdAt = OffsetDateTime.now(TimeZoneConfig.getZoneId());

	public Station() {
	}

	public @Nullable UUID getId() {
		return id;
	}

	public void setId(@Nullable UUID id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public @Nullable String getBrand() {
		return brand;
	}

	public void setBrand(@Nullable String brand) {
		this.brand = brand;
	}

	public StationType getStationType() {
		return stationType;
	}

	public void setStationType(StationType stationType) {
		this.stationType = stationType;
	}

	public @Nullable String getStreet() {
		return street;
	}

	public void setStreet(@Nullable String street) {
		this.street = street;
	}

	public @Nullable String getHouseNumber() {
		return houseNumber;
	}

	public void setHouseNumber(@Nullable String houseNumber) {
		this.houseNumber = houseNumber;
	}

	public @Nullable String getPostalCode() {
		return postalCode;
	}

	public void setPostalCode(@Nullable String postalCode) {
		this.postalCode = postalCode;
	}

	public @Nullable String getCity() {
		return city;
	}

	public void setCity(@Nullable String city) {
		this.city = city;
	}

	public @Nullable String getCountry() {
		return country;
	}

	public void setCountry(@Nullable String country) {
		if (country != null) {
			country = country.trim().toUpperCase(Locale.ROOT);
			if (!country.matches("^[A-Z]{2}$")) {
				throw new IllegalArgumentException("Country must be a 2-letter ISO 3166 code: " + country);
			}
		}
		this.country = country;
	}

	public @Nullable Double getLatitude() {
		return latitude;
	}

	public void setLatitude(@Nullable Double latitude) {
		this.latitude = latitude;
	}

	public @Nullable Double getLongitude() {
		return longitude;
	}

	public void setLongitude(@Nullable Double longitude) {
		this.longitude = longitude;
	}

	public @Nullable Point getPoint() {
		return point;
	}

	public void setPoint(@Nullable Point point) {
		this.point = point;
	}

	public @Nullable String getNote() {
		return note;
	}

	public void setNote(@Nullable String note) {
		this.note = note;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
