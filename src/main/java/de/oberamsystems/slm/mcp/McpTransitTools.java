package de.oberamsystems.slm.mcp;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import de.oberamsystems.slm.model.TrainLine;
import de.oberamsystems.slm.model.TrainLineRepository;
import de.oberamsystems.slm.model.TrainStation2;
import de.oberamsystems.slm.model.TrainStation2Repository;
import de.oberamsystems.slm.model.TrainTrip2;
import de.oberamsystems.slm.model.TrainTrip2Repository;
import de.oberamsystems.slm.util.TrainLineComparator;

@Service
public class McpTransitTools {

	@Autowired
	private TrainLineRepository trainLineRepo;

	@Autowired
	private TrainStation2Repository trainStationRepo;

	@Autowired
	private TrainTrip2Repository trainTripRepo;

	@Tool(description = "List all train lines sorted deterministically by prefix category and line number (e.g. ICE, RE, S1, S2, U2)")
	public List<Map<String, Object>> listTrainLines() {
		return trainLineRepo.findAll().stream()
				.sorted(new TrainLineComparator())
				.map(line -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", line.getId());
					m.put("name", line.getName());
					m.put("description", line.getDescription());
					m.put("stationCount", line.getStations() != null ? line.getStations().size() : 0);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "List train stations sorted alphabetically by name, optionally filtered to stations served by a specific train line")
	public List<Map<String, Object>> listTrainStations(
			@ToolParam(description = "Optional train line ID (use listTrainLines to look up) to show only stations on that line", required = false) @Nullable Long lineId) {

		List<TrainStation2> stations;
		if (lineId != null) {
			TrainLine line = trainLineRepo.findById(lineId)
					.orElseThrow(() -> new IllegalArgumentException("Train line not found with ID: " + lineId));
			stations = line.getStations().stream()
					.sorted(Comparator.comparing(TrainStation2::getName, String.CASE_INSENSITIVE_ORDER))
					.collect(Collectors.toList());
		} else {
			stations = trainStationRepo.findAll().stream()
					.sorted(Comparator.comparing(TrainStation2::getName, String.CASE_INSENSITIVE_ORDER))
					.collect(Collectors.toList());
		}

		return stations.stream().map(s -> {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", s.getId());
			m.put("ds100", s.getDs100());
			m.put("name", s.getName());
			return m;
		}).collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent train trips ordered by most recent departure first")
	public List<Map<String, Object>> getTrainTrips(
			@ToolParam(description = "Maximum number of train trips to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		return trainTripRepo.findAll(Sort.by(Sort.Direction.DESC, "start")).stream()
				.limit(max)
				.map(t -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", t.getId());
					m.put("lineId", t.getLine() != null ? t.getLine().getId() : null);
					m.put("lineName", t.getLine() != null ? t.getLine().getName() : null);
					m.put("origin", t.getOrigin() != null ? t.getOrigin().getName() : null);
					m.put("destination", t.getDestination() != null ? t.getDestination().getName() : null);
					m.put("start", t.getStart() != null ? t.getStart().toString() : null);
					m.put("end", t.getEnd() != null ? t.getEnd().toString() : null);
					m.put("durationMinutes", t.getDuration() != null ? t.getDuration().toMinutes() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a completed train trip with line, origin station, destination station, and start/end times")
	public Map<String, Object> logTrainTrip(
			@ToolParam(description = "Departure time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "Arrival time in format YYYY-MM-DDTHH:mm") String endStr,
			@ToolParam(description = "Train line ID (use listTrainLines to look up)", required = false) @Nullable Long lineId,
			@ToolParam(description = "Train line name (e.g. 'S8', 'U2') if lineId is omitted", required = false) @Nullable String lineName,
			@ToolParam(description = "Origin station ID (use listTrainStations to look up)") Long originStationId,
			@ToolParam(description = "Destination station ID (use listTrainStations to look up)") Long destinationStationId) {

		TrainLine line = resolveLine(lineId, lineName);
		TrainStation2 origin = trainStationRepo.findById(originStationId)
				.orElseThrow(() -> new IllegalArgumentException("Origin station not found with ID: " + originStationId));
		TrainStation2 destination = trainStationRepo.findById(destinationStationId)
				.orElseThrow(() -> new IllegalArgumentException("Destination station not found with ID: " + destinationStationId));

		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}

		TrainTrip2 trip = new TrainTrip2(null, line, origin, destination, start, end, null);
		trip = trainTripRepo.save(trip);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", trip.getId());
		res.put("line", line.getName());
		res.put("origin", origin.getName());
		res.put("destination", destination.getName());
		res.put("start", trip.getStart().toString());
		res.put("end", trip.getEnd().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	private TrainLine resolveLine(@Nullable Long lineId, @Nullable String lineName) {
		if (lineId != null) {
			return trainLineRepo.findById(lineId)
					.orElseThrow(() -> new IllegalArgumentException("Train line not found with ID: " + lineId));
		}
		if (lineName != null && !lineName.isBlank()) {
			String needle = lineName.trim();
			return trainLineRepo.findAll().stream()
					.filter(l -> l.getName().equalsIgnoreCase(needle))
					.findFirst()
					.or(() -> trainLineRepo.findAll().stream()
							.filter(l -> l.getName().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))
							.findFirst())
					.orElseThrow(() -> new IllegalArgumentException("Train line not found with name: " + lineName));
		}
		throw new IllegalArgumentException("Either lineId or lineName must be provided");
	}
}
