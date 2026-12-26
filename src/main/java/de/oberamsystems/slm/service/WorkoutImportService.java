package de.oberamsystems.slm.service;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.SportSession;
import de.oberamsystems.slm.model.SportSessionRepository;
import de.oberamsystems.slm.model.SportType;
import de.oberamsystems.slm.model.SportTypeRepository;

/**
 * Pure-Java workout importer for GPX 1.1, Garmin Connect CSV, and Apple Health export.xml
 * into {@link SportSession} records (Part 4 P5, ADR 011 & ADR 056).
 */
@Service
public class WorkoutImportService {

	public record ParsedWorkout(
			String activityName,
			OffsetDateTime start,
			OffsetDateTime end,
			@Nullable Double distanceKm,
			@Nullable Double elevationGainM,
			@Nullable Integer avgHeartRate,
			@Nullable String sourceLabel) {
	}

	public record WorkoutImportSummary(
			int parsedCount,
			int importedCount,
			int skippedDuplicates) {
	}

	private final SportSessionRepository sportSessionRepo;
	private final SportTypeRepository sportTypeRepo;

	public WorkoutImportService(
			SportSessionRepository sportSessionRepo,
			SportTypeRepository sportTypeRepo) {
		this.sportSessionRepo = sportSessionRepo;
		this.sportTypeRepo = sportTypeRepo;
	}

	@Transactional
	public WorkoutImportSummary importFile(MultipartFile file) throws Exception {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("Uploaded workout file must not be empty.");
		}
		String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
		byte[] bytes = file.getBytes();

		List<ParsedWorkout> workouts;
		if (filename.endsWith(".gpx")) {
			workouts = parseGpx(bytes);
		} else if (filename.endsWith(".xml")) {
			workouts = parseAppleHealthXml(bytes);
		} else if (filename.endsWith(".csv")) {
			workouts = parseGarminCsv(bytes);
		} else {
			throw new IllegalArgumentException("Unsupported workout format. Supported: .gpx, .csv (Garmin), .xml (Apple Health).");
		}
		return persistWorkouts(workouts);
	}

	@Transactional
	public WorkoutImportSummary persistWorkouts(List<ParsedWorkout> workouts) {
		List<SportSession> existing = sportSessionRepo.findAll();
		List<SportType> types = new ArrayList<>(sportTypeRepo.findAll());

		int imported = 0;
		int skipped = 0;
		for (ParsedWorkout w : workouts) {
			if (w.end() == null || !w.end().isAfter(w.start())) {
				continue;
			}
			SportType type = resolveOrCreateSportType(types, w.activityName());
			boolean duplicate = existing.stream().anyMatch(s -> isDuplicate(s, type, w.start()));
			if (duplicate) {
				skipped++;
				continue;
			}
			SportSession session = new SportSession();
			session.setType(type);
			session.setStart(w.start());
			session.setEnd(w.end());
			session.setStatus("COMPLETED");
			session.setComment(formatComment(w));
			SportSession saved = sportSessionRepo.save(session);
			existing.add(saved);
			imported++;
		}
		return new WorkoutImportSummary(workouts.size(), imported, skipped);
	}

	public static List<ParsedWorkout> parseGpx(byte[] bytes) throws Exception {
		XMLInputFactory factory = safeXmlFactory();
		XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
		ZoneId zone = TimeZoneConfig.getZoneId();

		String trackName = "Workout";
		String trackType = null;
		OffsetDateTime firstTime = null;
		OffsetDateTime lastTime = null;
		Double prevLat = null;
		Double prevLon = null;
		Double prevEle = null;
		double totalDistKm = 0.0;
		double elevationGainM = 0.0;
		long hrSum = 0;
		int hrCount = 0;

		boolean inTrk = false;
		boolean inTrkPt = false;
		String currentElem = "";

		while (reader.hasNext()) {
			int ev = reader.next();
			if (ev == XMLStreamConstants.START_ELEMENT) {
				String local = reader.getLocalName();
				currentElem = local;
				if ("trk".equalsIgnoreCase(local)) {
					inTrk = true;
				} else if ("trkpt".equalsIgnoreCase(local)) {
					inTrkPt = true;
					String latStr = reader.getAttributeValue(null, "lat");
					String lonStr = reader.getAttributeValue(null, "lon");
					if (latStr != null && lonStr != null) {
						double lat = Double.parseDouble(latStr);
						double lon = Double.parseDouble(lonStr);
						if (prevLat != null && prevLon != null) {
							totalDistKm += haversineKm(prevLat, prevLon, lat, lon);
						}
						prevLat = lat;
						prevLon = lon;
					}
				}
			} else if (ev == XMLStreamConstants.CHARACTERS) {
				String text = reader.getText().trim();
				if (text.isEmpty()) {
					continue;
				}
				if (inTrk && !inTrkPt && "name".equalsIgnoreCase(currentElem)) {
					trackName = text;
				} else if (inTrk && !inTrkPt && "type".equalsIgnoreCase(currentElem)) {
					trackType = text;
				} else if (inTrkPt && "ele".equalsIgnoreCase(currentElem)) {
					double ele = Double.parseDouble(text);
					if (prevEle != null && ele > prevEle) {
						elevationGainM += (ele - prevEle);
					}
					prevEle = ele;
				} else if (inTrkPt && "time".equalsIgnoreCase(currentElem)) {
					OffsetDateTime t = OffsetDateTime.parse(text).atZoneSameInstant(zone).toOffsetDateTime();
					if (firstTime == null || t.isBefore(firstTime)) {
						firstTime = t;
					}
					if (lastTime == null || t.isAfter(lastTime)) {
						lastTime = t;
					}
				} else if (inTrkPt && "hr".equalsIgnoreCase(currentElem)) {
					try {
						hrSum += Integer.parseInt(text);
						hrCount++;
					} catch (NumberFormatException ignored) {
						// ignore non-integer hr
					}
				}
			} else if (ev == XMLStreamConstants.END_ELEMENT) {
				String local = reader.getLocalName();
				if ("trkpt".equalsIgnoreCase(local)) {
					inTrkPt = false;
				} else if ("trk".equalsIgnoreCase(local)) {
					inTrk = false;
				}
				currentElem = "";
			}
		}
		reader.close();

		if (firstTime == null || lastTime == null || !lastTime.isAfter(firstTime)) {
			return List.of();
		}
		String activity = (trackType != null && !trackType.isBlank()) ? mapActivityName(trackType) : mapActivityName(trackName);
		return List.of(new ParsedWorkout(
				activity,
				firstTime,
				lastTime,
				totalDistKm > 0 ? Math.round(totalDistKm * 100.0) / 100.0 : null,
				elevationGainM > 0 ? Math.round(elevationGainM * 10.0) / 10.0 : null,
				hrCount > 0 ? (int) Math.round((double) hrSum / hrCount) : null,
				"GPX: " + trackName));
	}

	public static List<ParsedWorkout> parseAppleHealthXml(byte[] bytes) throws Exception {
		XMLInputFactory factory = safeXmlFactory();
		XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
		DateTimeFormatter appleFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z");
		ZoneId zone = TimeZoneConfig.getZoneId();
		List<ParsedWorkout> list = new ArrayList<>();

		while (reader.hasNext()) {
			int ev = reader.next();
			if (ev == XMLStreamConstants.START_ELEMENT && "Workout".equals(reader.getLocalName())) {
				String rawType = reader.getAttributeValue(null, "workoutActivityType");
				String startStr = reader.getAttributeValue(null, "startDate");
				String endStr = reader.getAttributeValue(null, "endDate");
				String distStr = reader.getAttributeValue(null, "totalDistance");
				if (startStr == null || endStr == null) {
					continue;
				}
				try {
					OffsetDateTime start = OffsetDateTime.parse(startStr, appleFmt).atZoneSameInstant(zone).toOffsetDateTime();
					OffsetDateTime end = OffsetDateTime.parse(endStr, appleFmt).atZoneSameInstant(zone).toOffsetDateTime();
					Double distKm = null;
					if (distStr != null && !distStr.isBlank()) {
						distKm = Math.round(Double.parseDouble(distStr) * 100.0) / 100.0;
					}
					list.add(new ParsedWorkout(
							mapActivityName(rawType != null ? rawType.replace("HKWorkoutActivityType", "") : "Workout"),
							start, end, distKm, null, null, "Apple Health"));
				} catch (Exception ignored) {
					// skip malformed workout record
				}
			}
		}
		reader.close();
		return list;
	}

	public static List<ParsedWorkout> parseGarminCsv(byte[] bytes) throws Exception {
		ZoneId zone = TimeZoneConfig.getZoneId();
		List<ParsedWorkout> list = new ArrayList<>();
		try (BufferedReader br = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
			String headerLine = br.readLine();
			if (headerLine == null) {
				return list;
			}
			List<String> headers = splitCsvLine(headerLine);
			int typeIdx = findHeader(headers, "activity type", "aktivitätstyp");
			int dateIdx = findHeader(headers, "date", "datum");
			int timeIdx = findHeader(headers, "time", "zeit", "duration", "dauer");
			int distIdx = findHeader(headers, "distance", "distanz");
			int hrIdx = findHeader(headers, "avg hr", "ø hf", "average hr");
			int titleIdx = findHeader(headers, "title", "titel");

			if (dateIdx < 0 || timeIdx < 0) {
				return list;
			}
			DateTimeFormatter dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
			String line;
			while ((line = br.readLine()) != null) {
				if (line.isBlank()) {
					continue;
				}
				List<String> cols = splitCsvLine(line);
				if (cols.size() <= Math.max(dateIdx, timeIdx)) {
					continue;
				}
				try {
					String dateRaw = cols.get(dateIdx).trim();
					OffsetDateTime start = LocalDateTime.parse(dateRaw, dtFmt).atZone(zone).toOffsetDateTime();
					Duration dur = parseHmsDuration(cols.get(timeIdx).trim());
					if (dur.isZero() || dur.isNegative()) {
						continue;
					}
					String typeRaw = typeIdx >= 0 && typeIdx < cols.size() ? cols.get(typeIdx) : "Workout";
					Double distKm = null;
					if (distIdx >= 0 && distIdx < cols.size()) {
						var dec = DocumentOcrService.parseGermanDecimal(cols.get(distIdx));
						if (dec != null) {
							distKm = dec.doubleValue();
						}
					}
					Integer avgHr = null;
					if (hrIdx >= 0 && hrIdx < cols.size()) {
						String hrStr = cols.get(hrIdx).trim();
						if (hrStr.matches("\\d+")) {
							avgHr = Integer.parseInt(hrStr);
						}
					}
					String title = titleIdx >= 0 && titleIdx < cols.size() ? cols.get(titleIdx).trim() : "Garmin";
					list.add(new ParsedWorkout(
							mapActivityName(typeRaw), start, start.plus(dur), distKm, null, avgHr, "Garmin: " + title));
				} catch (Exception ignored) {
					// skip unparseable row
				}
			}
		}
		return list;
	}

	private SportType resolveOrCreateSportType(List<SportType> cache, String name) {
		for (SportType st : cache) {
			if (st.getName() != null && st.getName().equalsIgnoreCase(name)) {
				return st;
			}
		}
		SportType created = new SportType();
		created.setName(name);
		SportType saved = sportTypeRepo.save(created);
		cache.add(saved);
		return saved;
	}

	private static boolean isDuplicate(SportSession existing, SportType type, OffsetDateTime start) {
		if (existing.getStart() == null) {
			return false;
		}
		long diffSecs = Math.abs(Duration.between(existing.getStart(), start).toSeconds());
		if (diffSecs > 120) {
			return false;
		}
		if (existing.getType() != null && type.getId() != null && existing.getType().getId() != null) {
			return type.getId().equals(existing.getType().getId());
		}
		return true;
	}

	private static String formatComment(ParsedWorkout w) {
		List<String> parts = new ArrayList<>();
		if (w.sourceLabel() != null && !w.sourceLabel().isBlank()) {
			parts.add(w.sourceLabel());
		}
		if (w.distanceKm() != null) {
			parts.add(String.format(Locale.ROOT, "%.2f km", w.distanceKm()));
		}
		if (w.elevationGainM() != null) {
			parts.add(String.format(Locale.ROOT, "+%.0f m elev", w.elevationGainM()));
		}
		if (w.avgHeartRate() != null) {
			parts.add("Avg HR " + w.avgHeartRate() + " bpm");
		}
		return String.join(" | ", parts);
	}

	private static String mapActivityName(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return "Workout";
		}
		String l = raw.trim().toLowerCase(Locale.ROOT);
		if (l.contains("run") || l.contains("lauf") || l.contains("jog")) return "Running";
		if (l.contains("cycl") || l.contains("bike") || l.contains("rad")) return "Cycling";
		if (l.contains("swim") || l.contains("schwimm")) return "Swimming";
		if (l.contains("hik") || l.contains("wander")) return "Hiking";
		if (l.contains("walk") || l.contains("spazier")) return "Walking";
		if (l.contains("strength") || l.contains("kraft") || l.contains("gym")) return "Strength Training";
		if (l.contains("yoga")) return "Yoga";
		return raw.trim();
	}

	private static XMLInputFactory safeXmlFactory() {
		XMLInputFactory f = XMLInputFactory.newInstance();
		f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
		f.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
		f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		return f;
	}

	private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
		double r = 6371.0;
		double dLat = Math.toRadians(lat2 - lat1);
		double dLon = Math.toRadians(lon2 - lon1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
				+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
				* Math.sin(dLon / 2) * Math.sin(dLon / 2);
		return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
	}

	private static Duration parseHmsDuration(String raw) {
		int dot = raw.indexOf('.');
		String clean = dot >= 0 ? raw.substring(0, dot) : raw;
		String[] parts = clean.split(":", -1);
		if (parts.length == 3) {
			return Duration.ofHours(Long.parseLong(parts[0]))
					.plusMinutes(Long.parseLong(parts[1]))
					.plusSeconds(Long.parseLong(parts[2]));
		}
		if (parts.length == 2) {
			return Duration.ofMinutes(Long.parseLong(parts[0])).plusSeconds(Long.parseLong(parts[1]));
		}
		return Duration.ZERO;
	}

	private static int findHeader(List<String> headers, String... candidates) {
		for (int i = 0; i < headers.size(); i++) {
			String h = headers.get(i).trim().toLowerCase(Locale.ROOT);
			for (String c : candidates) {
				if (h.equals(c)) {
					return i;
				}
			}
		}
		return -1;
	}

	private static List<String> splitCsvLine(String line) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		boolean inQuotes = false;
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == '"') {
				inQuotes = !inQuotes;
			} else if (c == ',' && !inQuotes) {
				out.add(cur.toString().trim());
				cur.setLength(0);
			} else {
				cur.append(c);
			}
		}
		out.add(cur.toString().trim());
		return out;
	}
}
