package de.oberamsystems.slm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.mcp.McpAcademicTools;
import de.oberamsystems.slm.mcp.McpHumanTools;
import de.oberamsystems.slm.mcp.McpMedicalTools;
import de.oberamsystems.slm.mcp.McpVehicleTools;
import de.oberamsystems.slm.model.Speciality;
import de.oberamsystems.slm.model.SpecialityRepository;

@Transactional
public class McpPhase3ToolsIT extends AbstractIntegrationTest {

	@Autowired
	private ToolCallbackProvider slmMcpToolCallbackProvider;

	@Autowired
	private McpVehicleTools vehicleTools;

	@Autowired
	private McpMedicalTools medicalTools;

	@Autowired
	private McpAcademicTools academicTools;

	@Autowired
	private McpHumanTools humanTools;

	@Autowired
	private SpecialityRepository specialityRepo;

	@Test
	void mcpServerRegistersAllPhase3Tools() {
		Set<String> toolNames = Arrays.stream(slmMcpToolCallbackProvider.getToolCallbacks())
				.map(tc -> tc.getToolDefinition().name())
				.collect(Collectors.toSet());

		assertTrue(toolNames.contains("listPoints"));
		assertTrue(toolNames.contains("createPoint"));
		assertTrue(toolNames.contains("listSpecialities"));
		assertTrue(toolNames.contains("createDoctor"));
		assertTrue(toolNames.contains("createCourse"));
		assertTrue(toolNames.contains("listSelfies"));
		assertTrue(toolNames.size() >= 88, "Expected at least 88 registered MCP tools, got " + toolNames.size());
	}

	@Test
	void phase3SpatialMedicalAcademicAndSelfieToolsWorkEndToEnd() {
		Map<String, Object> point = vehicleTools.createPoint("Marienplatz", "Munich city center", 48.137154, 11.576124, false);
		assertEquals("SUCCESS", point.get("status"));
		Long pointId = (Long) point.get("id");
		assertNotNull(pointId);

		List<Map<String, Object>> points = vehicleTools.listPoints("marien");
		assertFalse(points.isEmpty());
		assertEquals("Marienplatz", points.get(0).get("name"));

		Speciality spec = specialityRepo.save(new Speciality(null, "Cardiology"));
		assertFalse(medicalTools.listSpecialities().isEmpty());

		Map<String, Object> doctor = medicalTools.createDoctor(
				"Max", "Mustermann", spec.getId(), null, "Kaufingerstr. 1", "Munich", "80331", pointId);
		assertEquals("SUCCESS", doctor.get("status"));
		assertEquals("Cardiology", doctor.get("speciality"));

		Map<String, Object> course = academicTools.createCourse(
				"Distributed Systems", "IN2259", "WS 2026/27", new BigDecimal("5.0"), null, "MI HS 1", "Consensus & Raft");
		assertEquals("SUCCESS", course.get("status"));
		assertEquals("Distributed Systems", course.get("title"));

		assertNotNull(humanTools.listSelfies(10));
	}
}
