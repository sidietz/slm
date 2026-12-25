package de.oberamsystems.slm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;

import de.oberamsystems.slm.config.ChatProperties;
import de.oberamsystems.slm.mcp.ChatToolDomain;
import de.oberamsystems.slm.service.SlmChatService.ChatReply;
import de.oberamsystems.slm.service.SlmChatService.ChatTurn;

class SlmChatServiceTest {

	@Test
	void buildSystemPromptContainsWorkingSessionGuidanceAndTimezone() {
		ChatModel chatModel = mock(ChatModel.class);
		ToolCallbackProvider toolProvider = () -> new ToolCallback[0];
		ChatProperties props = new ChatProperties();

		SlmChatService service = new SlmChatService(
				chatModel, toolProvider, props, "http://192.168.168.55:9931", "Qwen4-35B-A3B");

		String prompt = service.buildSystemPrompt();
		assertTrue(prompt.contains("getRecentWorkingSessions"));
		assertTrue(prompt.contains("listWorkingContracts"));
		assertTrue(prompt.contains("logWorkingSession"));
		assertTrue(prompt.contains("getRecentFreelanceSessions"));
		assertTrue(prompt.contains("logFreelanceSession"));
		assertTrue(prompt.contains("getNextcloudEvents"));
		assertTrue(prompt.contains("getAccountingSummary"));
		assertTrue(prompt.contains("Europe/Berlin"));
	}

	@Test
	void toolDomainPresetsRestrictCallbacksAndReportActiveToolCount() {
		ChatModel chatModel = mock(ChatModel.class);
		when(chatModel.getOptions()).thenReturn(ChatOptions.builder().model("Qwen4-35B-A3B").build());
		when(chatModel.call(any(Prompt.class)))
				.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("You have 2 events.")))));

		ToolCallback cb1 = mock(ToolCallback.class);
		ToolCallback cb2 = mock(ToolCallback.class);
		ToolCallback cb3 = mock(ToolCallback.class);
		ToolCallbackProvider allProvider = () -> new ToolCallback[] { cb1, cb2, cb3 };
		Map<ChatToolDomain, ToolCallback[]> domainMap = Map.of(
				ChatToolDomain.ALL, new ToolCallback[] { cb1, cb2, cb3 },
				ChatToolDomain.CALENDAR_TASKS, new ToolCallback[] { cb1 });

		SlmChatService service = new SlmChatService(
				chatModel, allProvider, domainMap, new ChatProperties(), "http://192.168.168.55:9931", "Qwen4-35B-A3B");

		assertEquals(3, service.getToolCallbacks(ChatToolDomain.ALL).length);
		assertEquals(1, service.getToolCallbacks(ChatToolDomain.CALENDAR_TASKS).length);
		assertTrue(service.buildSystemPrompt(ChatToolDomain.CALENDAR_TASKS).contains("Calendar & Tasks (1 tools loaded)"));

		ChatReply reply = service.chat(new ArrayList<>(), "What is on my calendar?", ChatToolDomain.CALENDAR_TASKS);
		assertFalse(reply.error());
		assertEquals("CALENDAR_TASKS", reply.toolDomain());
		assertEquals(1, reply.activeToolCount());
	}

	@Test
	void trimHistoryToContextWindowDropsOldestTurnsWhenExceedingBudget() {
		ChatModel chatModel = mock(ChatModel.class);
		ToolCallbackProvider toolProvider = () -> new ToolCallback[0];
		ChatProperties props = new ChatProperties();
		props.setContextWindowTokens(2048);
		props.setSystemPromptReserveTokens(1024); // budget = 1024 tokens (~4096 chars)

		SlmChatService service = new SlmChatService(
				chatModel, toolProvider, props, "http://192.168.168.55:9931", "Qwen4-35B-A3B");

		List<ChatTurn> history = new ArrayList<>();
		String bigBlock = "x".repeat(2500);
		history.add(new ChatTurn("user", "oldest-" + bigBlock, "08:00"));
		history.add(new ChatTurn("assistant", "second-" + bigBlock, "08:01"));
		history.add(new ChatTurn("user", "latest-short", "08:02"));

		service.trimHistoryToContextWindow(history);

		assertTrue(history.size() < 3);
		assertEquals("latest-short", history.get(history.size() - 1).content());
	}

	@Test
	void chatAppendsTurnsAndReturnsReply() {
		ChatModel chatModel = mock(ChatModel.class);
		when(chatModel.getOptions()).thenReturn(ChatOptions.builder().model("Qwen4-35B-A3B").build());
		when(chatModel.call(any(Prompt.class)))
				.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("Logged working session!")))));
		ToolCallbackProvider toolProvider = () -> new ToolCallback[0];
		ChatProperties props = new ChatProperties();

		SlmChatService service = new SlmChatService(
				chatModel, toolProvider, props, "http://192.168.168.55:9931", "Qwen4-35B-A3B");

		List<ChatTurn> history = new ArrayList<>();
		ChatReply reply = service.chat(history, "Record a working session from 8.15 am to 4.45 pm");

		assertFalse(reply.error());
		assertEquals("Logged working session!", reply.reply());
		assertEquals("Qwen4-35B-A3B", reply.model());
		assertEquals(100_000, reply.contextWindowTokens());
		assertEquals(2, history.size());
		assertEquals("user", history.get(0).role());
		assertEquals("assistant", history.get(1).role());
	}

	@Test
	void chatHandlesLlmExceptionGracefully() {
		ChatModel chatModel = mock(ChatModel.class);
		when(chatModel.getOptions()).thenReturn(ChatOptions.builder().model("Qwen4-35B-A3B").build());
		when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("Connection refused"));
		ToolCallbackProvider toolProvider = () -> new ToolCallback[0];
		ChatProperties props = new ChatProperties();

		SlmChatService service = new SlmChatService(
				chatModel, toolProvider, props, "http://192.168.168.55:9931", "Qwen4-35B-A3B");

		List<ChatTurn> history = new ArrayList<>();
		ChatReply reply = service.chat(history, "Hello");

		assertTrue(reply.error());
		assertTrue(reply.reply().contains("Qwen4-35B-A3B"));
		assertTrue(reply.reply().contains("192.168.168.55:9931"));
		assertTrue(reply.reply().contains("Connection refused"));
	}
}
