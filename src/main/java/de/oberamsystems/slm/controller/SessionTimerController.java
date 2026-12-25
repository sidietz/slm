package de.oberamsystems.slm.controller;

import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.oberamsystems.slm.service.SessionTimerService;
import de.oberamsystems.slm.service.SessionTimerService.ActiveTimerView;
import de.oberamsystems.slm.service.SessionTimerService.StartTimerRequest;

@RestController
@RequestMapping("/sessions/api/timer")
public class SessionTimerController {

	public record StopTimerRequest(
			@Nullable Integer focusRating,
			@Nullable String outcomeSummary,
			@Nullable String comment) {
	}

	private final SessionTimerService timerService;

	public SessionTimerController(SessionTimerService timerService) {
		this.timerService = timerService;
	}

	@GetMapping("/active")
	public ActiveTimerView getActive() {
		return timerService.getActiveTimer();
	}

	@GetMapping("/options")
	public Map<String, Object> getOptions() {
		return timerService.getQuickStartOptions();
	}

	@PostMapping("/start")
	public ResponseEntity<?> start(@RequestBody StartTimerRequest req) {
		try {
			return ResponseEntity.ok(timerService.startTimer(req));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of(
					"status", "ERROR",
					"message", ex.getMessage() != null ? ex.getMessage() : "Could not start timer"));
		}
	}

	@PostMapping("/{id}/pause")
	public ResponseEntity<?> pause(@PathVariable UUID id) {
		try {
			return ResponseEntity.ok(timerService.pauseTimer(id));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of(
					"status", "ERROR",
					"message", ex.getMessage() != null ? ex.getMessage() : "Could not pause timer"));
		}
	}

	@PostMapping("/{id}/resume")
	public ResponseEntity<?> resume(@PathVariable UUID id) {
		try {
			return ResponseEntity.ok(timerService.resumeTimer(id));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of(
					"status", "ERROR",
					"message", ex.getMessage() != null ? ex.getMessage() : "Could not resume timer"));
		}
	}

	@PostMapping("/{id}/stop")
	public ResponseEntity<?> stop(
			@PathVariable UUID id,
			@RequestBody(required = false) @Nullable StopTimerRequest req) {
		try {
			Integer rating = req != null ? req.focusRating() : null;
			String outcome = req != null ? req.outcomeSummary() : null;
			String comment = req != null ? req.comment() : null;
			return ResponseEntity.ok(timerService.stopTimer(id, rating, outcome, comment));
		} catch (Exception ex) {
			return ResponseEntity.badRequest().body(Map.of(
					"status", "ERROR",
					"message", ex.getMessage() != null ? ex.getMessage() : "Could not stop timer"));
		}
	}
}
