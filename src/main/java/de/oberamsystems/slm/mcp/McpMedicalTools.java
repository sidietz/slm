package de.oberamsystems.slm.mcp;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.Appointment;
import de.oberamsystems.slm.model.AppointmentRepository;
import de.oberamsystems.slm.model.Doctor;
import de.oberamsystems.slm.model.DoctorRepository;
import de.oberamsystems.slm.model.Point;
import de.oberamsystems.slm.model.PointRepository;
import de.oberamsystems.slm.model.Speciality;
import de.oberamsystems.slm.model.SpecialityRepository;

@Service
public class McpMedicalTools {

	@Autowired
	private AppointmentRepository appointmentRepo;

	@Autowired
	private DoctorRepository doctorRepo;

	@Autowired
	private SpecialityRepository specialityRepo;

	@Autowired
	private PointRepository pointRepo;

	@Tool(description = "Retrieve upcoming medical and doctor appointments with doctor details, speciality, and practice distance")
	public List<Map<String, Object>> getUpcomingAppointments() {
		List<Appointment> all = appointmentRepo.findAll();
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());

		List<Appointment> upcoming = all.stream()
				.filter(a -> a.getStart() != null && !a.getStart().isBefore(now.minusHours(2)))
				.sorted(Comparator.comparing(Appointment::getStart))
				.toList();

		List<Map<String, Object>> result = new ArrayList<>();
		for (Appointment a : upcoming) {
			Map<String, Object> m = new HashMap<>();
			m.put("id", a.getId());
			m.put("start", a.getStart() != null ? a.getStart().toString() : null);
			m.put("end", a.getEnd() != null ? a.getEnd().toString() : null);
			m.put("comment", a.getComment());

			Doctor doc = a.getDoctor();
			if (doc != null) {
				m.put("doctorName", doc.getFirstname() + " " + doc.getLastname());
				m.put("speciality", doc.getSpeciality() != null ? doc.getSpeciality().getTitle() : null);
				m.put("city", doc.getCity());
				m.put("airDistanceKm", doc.getAirDistance() != null ? String.format("%.2f", doc.getAirDistance() / 1000.0) : null);
			}
			result.add(m);
		}

		return result;
	}

	@Tool(description = "Search doctors by speciality keyword or doctor name, with practice location and distance from home")
	public List<Map<String, Object>> searchDoctors(
			@ToolParam(description = "Keyword to search (speciality, doctor name, or city)", required = false) String query) {

		List<Doctor> all = doctorRepo.findAll();
		String q = (query != null) ? query.trim().toLowerCase(Locale.ROOT) : "";

		List<Doctor> matched = all.stream()
				.filter(d -> {
					if (q.isEmpty()) return true;
					String fn = d.getFirstname() != null ? d.getFirstname().toLowerCase(Locale.ROOT) : "";
					String ln = d.getLastname() != null ? d.getLastname().toLowerCase(Locale.ROOT) : "";
					String city = d.getCity() != null ? d.getCity().toLowerCase(Locale.ROOT) : "";
					String spec = (d.getSpeciality() != null && d.getSpeciality().getTitle() != null)
							? d.getSpeciality().getTitle().toLowerCase(Locale.ROOT) : "";
					return fn.contains(q) || ln.contains(q) || city.contains(q) || spec.contains(q);
				})
				.sorted(Comparator.comparing(Doctor::getLastname, Comparator.nullsLast(Comparator.naturalOrder())))
				.toList();

		List<Map<String, Object>> result = new ArrayList<>();
		for (Doctor d : matched) {
			Map<String, Object> m = new HashMap<>();
			m.put("id", d.getId());
			m.put("name", d.getFirstname() + " " + d.getLastname());
			m.put("speciality", d.getSpeciality() != null ? d.getSpeciality().getTitle() : null);
			m.put("city", d.getCity());
			m.put("place", d.getPlace());
			m.put("airDistanceKm", d.getAirDistance() != null ? String.format("%.2f", d.getAirDistance() / 1000.0) : null);
			result.add(m);
		}

		return result;
	}

	@Tool(description = "Schedule a new medical or doctor appointment")
	public Map<String, Object> scheduleAppointment(
			@ToolParam(description = "ID of the doctor") Long doctorId,
			@ToolParam(description = "Start datetime in format YYYY-MM-DDTHH:mm (e.g. 2026-11-05T10:00)") String startStr,
			@ToolParam(description = "End datetime in format YYYY-MM-DDTHH:mm (e.g. 2026-11-05T11:00)") String endStr,
			@ToolParam(description = "Appointment reason or comment (e.g. Annual checkup)", required = false) String comment) {

		Doctor doctor = doctorRepo.findById(doctorId)
				.orElseThrow(() -> new IllegalArgumentException("Doctor not found with ID: " + doctorId));

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime format: " + startStr + ", " + endStr);
		}

		Appointment app = new Appointment();
		app.setDoctor(doctor);
		app.setStart(start);
		app.setEnd(end);
		app.setComment(comment);
		app = appointmentRepo.save(app);

		Map<String, Object> res = new HashMap<>();
		res.put("id", app.getId());
		res.put("doctorName", doctor.getFirstname() + " " + doctor.getLastname());
		res.put("start", app.getStart().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all registered medical specialities sorted alphabetically by title")
	public List<Map<String, Object>> listSpecialities() {
		return specialityRepo.findAll().stream()
				.sorted(Comparator.comparing(Speciality::getTitle, String.CASE_INSENSITIVE_ORDER))
				.map(s -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", s.getId());
					m.put("title", s.getTitle());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Register a new doctor with name, medical speciality, address, and optional map point")
	public Map<String, Object> createDoctor(
			@ToolParam(description = "Doctor's first name") String firstname,
			@ToolParam(description = "Doctor's last name") String lastname,
			@ToolParam(description = "Speciality ID (use listSpecialities to look up)", required = false) @Nullable Long specialityId,
			@ToolParam(description = "Speciality title (matched case-insensitively if specialityId is omitted)", required = false) @Nullable String specialityTitle,
			@ToolParam(description = "Street/practice address") String place,
			@ToolParam(description = "City") String city,
			@ToolParam(description = "Postal code (PLZ)") String plz,
			@ToolParam(description = "Optional spatial Point ID (use listPoints to look up)", required = false) @Nullable Long pointId) {

		Speciality spec = resolveSpeciality(specialityId, specialityTitle);
		Point point = null;
		if (pointId != null) {
			point = pointRepo.findById(pointId)
					.orElseThrow(() -> new IllegalArgumentException("Point not found with ID: " + pointId));
		}

		Doctor doc = new Doctor(null, firstname.trim(), lastname.trim(), spec, place.trim(), city.trim(), plz.trim(), point, null, null);
		doc = doctorRepo.save(doc);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", doc.getId());
		res.put("name", doc.getFirstname() + " " + doc.getLastname());
		res.put("speciality", spec.getTitle());
		res.put("city", doc.getCity());
		res.put("status", "SUCCESS");
		return res;
	}

	private Speciality resolveSpeciality(@Nullable Long specialityId, @Nullable String specialityTitle) {
		if (specialityId != null) {
			return specialityRepo.findById(specialityId)
					.orElseThrow(() -> new IllegalArgumentException("Speciality not found with ID: " + specialityId));
		}
		if (specialityTitle != null && !specialityTitle.isBlank()) {
			String needle = specialityTitle.trim();
			return specialityRepo.findAll().stream()
					.filter(s -> s.getTitle().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> specialityRepo.findAll().stream()
							.filter(s -> s.getTitle().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Speciality not found with title: " + specialityTitle));
		}
		throw new IllegalArgumentException("Either specialityId or specialityTitle must be provided");
	}
}
