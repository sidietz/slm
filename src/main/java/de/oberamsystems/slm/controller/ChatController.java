package de.oberamsystems.slm.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpSession;

import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import de.oberamsystems.slm.service.SlmChatService;
import de.oberamsystems.slm.service.SlmChatService.ChatReply;
import de.oberamsystems.slm.service.SlmChatService.ChatTurn;

@Controller
public class ChatController {

	public static final String SESSION_HISTORY_KEY = "slmChatHistory";

	private final SlmChatService chatService;

	public ChatController(SlmChatService chatService) {
		this.chatService = chatService;
	}

	public record ChatMessageRequest(@Nullable String message) {
	}

	@GetMapping("/chat")
	public String chatPage(Model model, HttpSession session) {
		List<ChatTurn> history = getOrCreateHistory(session);
		model.addAttribute("history", history);
		model.addAttribute("modelName", chatService.getModelName());
		model.addAttribute("baseUrl", chatService.getBaseUrl());
		model.addAttribute("contextWindowTokens", chatService.getContextWindowTokens());
		model.addAttribute("estimatedTokens", chatService.estimateHistoryTokens(history));
		model.addAttribute("isChatPage", true);
		return "chat";
	}

	@PostMapping("/chat/message")
	@ResponseBody
	public ResponseEntity<ChatReply> sendMessage(@RequestBody ChatMessageRequest request, HttpSession session) {
		String message = request.message();
		if (message == null || message.isBlank()) {
			return ResponseEntity.badRequest().body(new ChatReply(
					"Please enter a message.",
					chatService.getModelName(),
					0,
					chatService.getContextWindowTokens(),
					true));
		}

		List<ChatTurn> history = getOrCreateHistory(session);
		ChatReply reply = chatService.chat(history, message);
		return ResponseEntity.ok(reply);
	}

	@PostMapping("/chat/reset")
	@ResponseBody
	public ResponseEntity<Map<String, String>> resetChat(HttpSession session) {
		session.removeAttribute(SESSION_HISTORY_KEY);
		return ResponseEntity.ok(Map.of("status", "CLEARED"));
	}

	@SuppressWarnings("unchecked")
	private List<ChatTurn> getOrCreateHistory(HttpSession session) {
		Object attr = session.getAttribute(SESSION_HISTORY_KEY);
		if (attr instanceof List<?> list) {
			return (List<ChatTurn>) list;
		}
		List<ChatTurn> history = new ArrayList<>();
		session.setAttribute(SESSION_HISTORY_KEY, history);
		return history;
	}
}
