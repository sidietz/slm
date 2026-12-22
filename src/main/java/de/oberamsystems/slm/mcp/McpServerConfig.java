package de.oberamsystems.slm.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpServerConfig {

	@Bean
	public ToolCallbackProvider slmMcpToolCallbackProvider(
			McpHumanTools humanTools,
			McpLifeEventTools lifeEventTools,
			McpSessionTools sessionTools,
			McpActivityTools activityTools,
			McpWellnessTools wellnessTools,
			McpMedicalTools medicalTools,
			McpAcademicTools academicTools,
			McpVehicleTools vehicleTools,
			McpTransitTools transitTools,
			McpDroneTools droneTools,
			McpSpendTools spendTools,
			McpAccountingTools accountingTools,
			McpTaxTools taxTools,
			McpBookTools bookTools,
			McpCalendarTools calendarTools,
			McpGiftTools giftTools,
			McpDateTools dateTools) {

		return MethodToolCallbackProvider.builder()
				.toolObjects(
						humanTools,
						lifeEventTools,
						sessionTools,
						activityTools,
						wellnessTools,
						medicalTools,
						academicTools,
						vehicleTools,
						transitTools,
						droneTools,
						spendTools,
						accountingTools,
						taxTools,
						bookTools,
						calendarTools,
						giftTools,
						dateTools)
				.build();
	}
}
