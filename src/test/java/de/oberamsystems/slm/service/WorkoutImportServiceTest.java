package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.oberamsystems.slm.service.WorkoutImportService.ParsedWorkout;

class WorkoutImportServiceTest {

	@Test
	void parsesGpxTrackWithDistanceElevationAndHeartRate() throws Exception {
		String gpx = """
				<?xml version="1.0" encoding="UTF-8"?>
				<gpx version="1.1" creator="SLM Test" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
				  <trk>
				    <name>Morning Run Isar</name>
				    <type>running</type>
				    <trkseg>
				      <trkpt lat="48.1351" lon="11.5820"><ele>515.0</ele><time>2026-12-20T08:00:00Z</time><extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>140</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
				      <trkpt lat="48.1441" lon="11.5820"><ele>535.0</ele><time>2026-12-20T08:15:00Z</time><extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>152</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
				      <trkpt lat="48.1531" lon="11.5820"><ele>540.0</ele><time>2026-12-20T08:30:00Z</time><extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>158</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
				    </trkseg>
				  </trk>
				</gpx>
				""";

		List<ParsedWorkout> workouts = WorkoutImportService.parseGpx(gpx.getBytes(StandardCharsets.UTF_8));
		assertEquals(1, workouts.size());
		ParsedWorkout w = workouts.get(0);
		assertEquals("Running", w.activityName());
		assertNotNull(w.distanceKm());
		assertTrue(w.distanceKm() > 1.8 && w.distanceKm() < 2.2);
		assertEquals(25.0, w.elevationGainM());
		assertEquals(150, w.avgHeartRate());
	}

	@Test
	void parsesAppleHealthXmlAndGarminCsv() throws Exception {
		String appleXml = """
				<HealthData>
				  <Workout workoutActivityType="HKWorkoutActivityTypeCycling" startDate="2026-12-18 10:00:00 +0100" endDate="2026-12-18 11:00:00 +0100" totalDistance="24.5" />
				</HealthData>
				""";
		List<ParsedWorkout> apple = WorkoutImportService.parseAppleHealthXml(appleXml.getBytes(StandardCharsets.UTF_8));
		assertEquals(1, apple.size());
		assertEquals("Cycling", apple.get(0).activityName());
		assertEquals(24.5, apple.get(0).distanceKm());

		String garminCsv = """
				Activity Type,Date,Title,Distance,Time,Avg HR
				Running,2026-12-19 07:30:00,Tempo Run,10.25,00:48:30,162
				""";
		List<ParsedWorkout> garmin = WorkoutImportService.parseGarminCsv(garminCsv.getBytes(StandardCharsets.UTF_8));
		assertEquals(1, garmin.size());
		assertEquals("Running", garmin.get(0).activityName());
		assertEquals(10.25, garmin.get(0).distanceKm());
		assertEquals(162, garmin.get(0).avgHeartRate());
	}
}
