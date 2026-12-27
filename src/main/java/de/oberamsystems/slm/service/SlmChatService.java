package de.oberamsystems.slm.service;

import java.io.Serializable;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.ChatProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mcp.ChatToolDomain;

@Service
public class SlmChatService {

	private static final Logger log = LoggerFactory.getLogger(SlmChatService.class);
	private static final DateTimeFormatter ISO_MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
	private static final DateTimeFormatter DISPLAY_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

	public record ChatTurn(String role, String content, String timestamp) implements Serializable {
	}

	public record ChatReply(
			String reply,
			String model,
			int estimatedTokens,
			int contextWindowTokens,
			boolean error,
			String toolDomain,
			int activeToolCount) {
	}

	private final ChatClient defaultChatClient;
	private final Map<ChatToolDomain, ChatClient> domainChatClients;
	private final ChatProperties chatProperties;
	private final Map<ChatToolDomain, ToolCallback[]> domainToolCallbacks;
	private final String baseUrl;
	private final String modelName;

	public SlmChatService(
			ChatModel chatModel,
			ToolCallbackProvider slmMcpToolCallbackProvider,
			ChatProperties chatProperties,
			String baseUrl,
			String modelName) {
		this(chatModel, slmMcpToolCallbackProvider, Map.of(), chatProperties, baseUrl, modelName);
	}

	@Autowired
	public SlmChatService(
			ChatModel chatModel,
			ToolCallbackProvider slmMcpToolCallbackProvider,
			Map<ChatToolDomain, ToolCallback[]> chatToolDomainCallbacks,
			ChatProperties chatProperties,
			@Value("${spring.ai.openai.base-url:http://192.168.168.55:9931}") String baseUrl,
			@Value("${spring.ai.openai.chat.options.model:Qwen4-35B-A3B}") String modelName) {
		this.chatProperties = chatProperties;
		this.baseUrl = baseUrl;
		this.modelName = modelName;

		Map<ChatToolDomain, ToolCallback[]> resolved = new EnumMap<>(ChatToolDomain.class);
		Map<ChatToolDomain, ChatClient> clients = new EnumMap<>(ChatToolDomain.class);
		ToolCallback[] allCallbacks = slmMcpToolCallbackProvider.getToolCallbacks();
		ChatClient baseClient = ChatClient.builder(chatModel)
				.defaultTools((Object[]) allCallbacks)
				.build();
		for (ChatToolDomain domain : ChatToolDomain.values()) {
			ToolCallback[] specific = chatToolDomainCallbacks.get(domain);
			if (specific != null) {
				resolved.put(domain, specific);
				clients.put(domain, ChatClient.builder(chatModel)
						.defaultTools((Object[]) specific)
						.build());
			} else {
				resolved.put(domain, allCallbacks);
				clients.put(domain, baseClient);
			}
		}
		this.defaultChatClient = baseClient;
		this.domainToolCallbacks = resolved;
		this.domainChatClients = clients;
	}

	public ChatReply chat(List<ChatTurn> history, String userMessage) {
		return chat(history, userMessage, ChatToolDomain.ALL);
	}

	public ChatReply chat(List<ChatTurn> history, String userMessage, ChatToolDomain domain) {
		ChatToolDomain effectiveDomain = domain != null ? domain : ChatToolDomain.ALL;
		ToolCallback[] activeCallbacks = getToolCallbacks(effectiveDomain);

		String trimmedInput = userMessage.trim();
		String nowTime = ZonedDateTime.now(TimeZoneConfig.getZoneId()).format(DISPLAY_TIME_FMT);
		history.add(new ChatTurn("user", trimmedInput, nowTime));

		trimHistoryToContextWindow(history);

		List<Message> springMessages = toSpringMessages(history);
		String systemPrompt = buildSystemPrompt(effectiveDomain);

		try {
			ChatClient client = domainChatClients.get(effectiveDomain);
			if (client == null) {
				client = defaultChatClient;
			}
			@Nullable String assistantContent = client.prompt()
					.system(systemPrompt)
					.messages(springMessages)
					.call()
					.content();

			String replyText = (assistantContent != null && !assistantContent.isBlank())
					? assistantContent.trim()
					: "Done.";

			String replyTime = ZonedDateTime.now(TimeZoneConfig.getZoneId()).format(DISPLAY_TIME_FMT);
			history.add(new ChatTurn("assistant", replyText, replyTime));
			trimHistoryToContextWindow(history);

			return new ChatReply(
					replyText,
					modelName,
					estimateTotalTokens(systemPrompt, history),
					chatProperties.getContextWindowTokens(),
					false,
					effectiveDomain.name(),
					activeCallbacks.length);
		} catch (Exception ex) {
			log.error("LLM chat call failed against {} (model {}): {}", baseUrl, modelName, ex.getMessage(), ex);
			String errorText = String.format(
					"Could not reach the configured LLM (%s at %s): %s",
					modelName, baseUrl, ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
			return new ChatReply(
					errorText,
					modelName,
					estimateTotalTokens(systemPrompt, history),
					chatProperties.getContextWindowTokens(),
					true,
					effectiveDomain.name(),
					activeCallbacks.length);
		}
	}

	public String buildSystemPrompt() {
		return buildSystemPrompt(ChatToolDomain.ALL);
	}

	public String buildSystemPrompt(ChatToolDomain domain) {
		ChatToolDomain effectiveDomain = domain != null ? domain : ChatToolDomain.ALL;
		ZonedDateTime now = ZonedDateTime.now(TimeZoneConfig.getZoneId());
		String dayOfWeek = now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
		String currentDateTime = now.format(ISO_MINUTE_FMT);
		String zoneId = TimeZoneConfig.getZoneId().getId();

		return """
				You are the built-in AI assistant for Simon's Life Manager (SLM).
				Current local date & time: %s (%s, timezone %s).
				Active tool scope: %s (%d tools loaded).

				Rules for using SLM MCP tools:
				1. Always use the provided SLM tools to inspect, create, or update records. Never fabricate IDs or claim to have saved data without actually calling the appropriate tool.
				2. Resolve relative dates and times (e.g. "today", "yesterday", "8.15 am to 4.45 pm") against the current local date & time above, formatted as YYYY-MM-DDTHH:mm.
				3. Distinguish contract-backed **Working Sessions** from **Freelance Sessions**:
				   - **Working Session** (employment contract): inspect `getRecentWorkingSessions(1)` or `listWorkingContracts` to resolve the active `workingContractId` (salary period is auto-resolved), then call `logWorkingSession`.
				   - **Freelance Session** (client/hourly billing): inspect `getRecentFreelanceSessions(1)` and inherit unchanged employer/client (`listEmployers`), project, hourly rate, billable flag, and task category unless overridden, then call `logFreelanceSession`.
				4. For **Nextcloud Calendar & Tasks** (CalDAV): use `getNextcloudEvents`, `listNextcloudTasks`, `createNextcloudTask` (supports optional `parentTaskId` or `parentTaskSummary` for 1-level subtasks), `toggleNextcloudTaskCompleted`, and `syncCalDavNow`.
				5. For **Finance, Accounting & Tax**: use `listAccountingAccounts`, `getAccountingSummary`, `recordLedgerTransfer`, `recordMultiSplitTransaction`, `getSalarySummary`, and `calculateMonthlyPayroll` when asked about balances, expenses, salary, or taxes.
				6. For **Academics & Learning Plans (Lernpläne)**: use `getCourses`, `getCourseDetails`, `getLectureNote`, `enqueueLearningPlanGeneration` (preferred non-blocking background job queue; poll with `getLearningPlanJob` / `listLearningPlanJobs`), `listLearningPlans`, `getLearningPlan`, `createLearningPlan`, `addLearningPlanTopic`, and `updateLearningPlanTopicStatus`.
				7. For **Live Timers, Universal Search & Life Reviews**: use `startSessionTimer` / `pauseSessionTimer` / `resumeSessionTimer` / `stopSessionTimer` / `getActiveSessionTimer`, `universalSearch` (cross-domain search), and `getLifeInsights` (weekly/monthly Four Pillars & correlation review).
				8. For **Document Vault, Background Jobs, Health / Lab & Drug Levels (TDM) & Receipt OCR**: use `listVaultDocuments`, `searchVaultDocuments`, `getExpiringDocuments`, `listBackgroundJobs`, `getBackgroundJobStatus`, `cancelBackgroundJob`, `listReceiptOcrDrafts`, `listLabReports`, `getLabReportDetails`, `getBiomarkerTrend`, `getDrugLevelHistory`, `listMedications`, `addMedication`, `updateMedicationDosage`, `logBiometric`, `listBiometrics`, `listVaccinations`, `logVaccination`, and `getDueVaccinations`.
				9. After executing any tool that creates or modifies a record, respond concisely with a clear confirmation listing the key saved fields.
				10. Reply in the same language the user writes in (English or German).
				""".formatted(
				currentDateTime,
				dayOfWeek,
				zoneId,
				effectiveDomain.getDisplayName(),
				getToolCallbacks(effectiveDomain).length);
	}

	public ToolCallback[] getToolCallbacks(ChatToolDomain domain) {
		ToolCallback[] callbacks = domainToolCallbacks.get(domain);
		return callbacks != null ? callbacks : new ToolCallback[0];
	}

	public Map<ChatToolDomain, Integer> getToolDomainCounts() {
		Map<ChatToolDomain, Integer> counts = new LinkedHashMap<>();
		for (ChatToolDomain domain : ChatToolDomain.values()) {
			counts.put(domain, getToolCallbacks(domain).length);
		}
		return counts;
	}

	public void trimHistoryToContextWindow(List<ChatTurn> history) {
		int budget = chatProperties.getHistoryTokenBudget();
		while (history.size() > 1 && estimateHistoryTokens(history) > budget) {
			history.remove(0);
		}
	}

	public int estimateHistoryTokens(List<ChatTurn> history) {
		int totalChars = 0;
		for (ChatTurn turn : history) {
			totalChars += turn.content().length() + 16;
		}
		return (totalChars + 3) / 4;
	}

	private int estimateTotalTokens(String systemPrompt, List<ChatTurn> history) {
		int systemTokens = (systemPrompt.length() + 3) / 4;
		return systemTokens + estimateHistoryTokens(history);
	}

	private List<Message> toSpringMessages(List<ChatTurn> history) {
		List<Message> messages = new ArrayList<>(history.size());
		for (ChatTurn turn : history) {
			if ("assistant".equals(turn.role())) {
				messages.add(new AssistantMessage(turn.content()));
			} else {
				messages.add(new UserMessage(turn.content()));
			}
		}
		return messages;
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public String getModelName() {
		return modelName;
	}

	public int getContextWindowTokens() {
		return chatProperties.getContextWindowTokens();
	}
}
