package de.oberamsystems.slm.mcp;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.ai.tool.ToolCallback;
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
			McpDateTools dateTools,
			McpDocumentTools documentTools,
			McpHealthTools healthTools) {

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
						dateTools,
						documentTools,
						healthTools)
				.build();
	}

	@Bean
	public Map<ChatToolDomain, ToolCallback[]> chatToolDomainCallbacks(
			ToolCallbackProvider slmMcpToolCallbackProvider,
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
			McpDateTools dateTools,
			McpDocumentTools documentTools,
			McpHealthTools healthTools) {

		Map<ChatToolDomain, ToolCallback[]> map = new EnumMap<>(ChatToolDomain.class);
		map.put(ChatToolDomain.ALL, slmMcpToolCallbackProvider.getToolCallbacks());
		map.put(ChatToolDomain.CALENDAR_TASKS, callbacksFor(calendarTools, lifeEventTools, medicalTools));
		map.put(ChatToolDomain.FINANCE_TAX, callbacksFor(accountingTools, taxTools, spendTools, giftTools, sessionTools, documentTools));
		map.put(ChatToolDomain.SESSIONS_WELLNESS, callbacksFor(sessionTools, wellnessTools, activityTools, bookTools, academicTools, healthTools));
		map.put(ChatToolDomain.PEOPLE_MOBILITY, callbacksFor(
				humanTools, lifeEventTools, giftTools, dateTools, medicalTools, healthTools, vehicleTools, transitTools, droneTools));
		return map;
	}

	private static ToolCallback[] callbacksFor(Object... toolObjects) {
		return MethodToolCallbackProvider.builder()
				.toolObjects(toolObjects)
				.build()
				.getToolCallbacks();
	}
}
