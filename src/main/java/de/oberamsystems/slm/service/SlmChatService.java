package de.oberamsystems.slm.service;

import java.io.Serializable;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.config.ChatProperties;
import de.oberamsystems.slm.config.TimeZoneConfig;

@Service
public class SlmChatService {

	private static final Logger log = LoggerFactory.getLogger(SlmChatService.class);
	private static final DateTimeFormatter ISO_MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
	private static final DateTimeFormatter DISPLAY_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

	public record ChatTurn(String role, String content, String timestamp) implements Serializable {
	}

	public record ChatReply(String reply, String model, int estimatedTokens, int contextWindowTokens, boolean error) {
	}

	private final ChatClient chatClient;
	private final ChatProperties chatProperties;
	private final String baseUrl;
	private final String modelName;

	public SlmChatService(
			ChatModel chatModel,
			ToolCallbackProvider slmMcpToolCallbackProvider,
			ChatProperties chatProperties,
			@Value("${spring.ai.openai.base-url:http://192.168.168.55:9931}") String baseUrl,
			@Value("${spring.ai.openai.chat.options.model:Qwen4-35B-A3B}") String modelName) {
		this.chatClient = ChatClient.builder(chatModel)
				.defaultToolCallbacks(slmMcpToolCallbackProvider.getToolCallbacks())
				.build();
		this.chatProperties = chatProperties;
		this.baseUrl = baseUrl;
		this.modelName = modelName;
	}

	public ChatReply chat(List<ChatTurn> history, String userMessage) {
		String trimmedInput = userMessage.trim();
		String nowTime = ZonedDateTime.now(TimeZoneConfig.getZoneId()).format(DISPLAY_TIME_FMT);
		history.add(new ChatTurn("user", trimmedInput, nowTime));

		trimHistoryToContextWindow(history);

		List<Message> springMessages = toSpringMessages(history);
		String systemPrompt = buildSystemPrompt();

		try {
			@Nullable String assistantContent = chatClient.prompt()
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
					false);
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
					true);
		}
	}

	public String buildSystemPrompt() {
		ZonedDateTime now = ZonedDateTime.now(TimeZoneConfig.getZoneId());
		String dayOfWeek = now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
		String currentDateTime = now.format(ISO_MINUTE_FMT);
		String zoneId = TimeZoneConfig.getZoneId().getId();

		return """
				You are the built-in AI assistant for Simon's Life Manager (SLM).
				Current local date & time: %s (%s, timezone %s).

				Rules for using SLM MCP tools:
				1. Always use the provided SLM tools to inspect, create, or update records. Never fabricate IDs or claim to have saved data without actually calling the appropriate tool.
				2. Resolve relative dates and times (e.g. "today", "yesterday", "8.15 am to 4.45 pm") against the current local date & time above, formatted as YYYY-MM-DDTHH:mm.
				3. When recording a working session and the user omits client/employer, project, hourly rate, billable flag, or task category:
				   - First call `getRecentWorkingSessions(1)` to inspect the most recently recorded working session, and assume unchanged client/employer, project, hourly rate, billable flag, and task category unless the user explicitly states otherwise.
				   - Then call `logWorkingSession` with the resolved times and details (or allow `inheritFromLast=true`).
				4. When the user mentions a specific client/employer name, verify or match it using `listEmployers` if needed.
				5. After executing any tool that creates or modifies a record, respond concisely with a clear confirmation listing the key saved fields (e.g., date, time range, duration, client/employer, project, hourly rate).
				6. Reply in the same language the user writes in (English or German).
				""".formatted(currentDateTime, dayOfWeek, zoneId);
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
