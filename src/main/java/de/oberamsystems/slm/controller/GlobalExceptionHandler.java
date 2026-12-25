package de.oberamsystems.slm.controller;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;

import jakarta.servlet.http.HttpServletRequest;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import de.oberamsystems.slm.config.TimeZoneConfig;

@ControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
	private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

	@ExceptionHandler(NoResourceFoundException.class)
	public Object handleNotFound(NoResourceFoundException ex, HttpServletRequest request) {
		log.warn("Resource not found at {}: {}", request.getRequestURI(), ex.getMessage());
		return buildErrorResponse(
				HttpStatus.NOT_FOUND,
				"The requested page or resource could not be found.",
				request.getRequestURI(),
				request);
	}

	@ExceptionHandler(ResponseStatusException.class)
	public Object handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
		HttpStatusCode status = ex.getStatusCode();
		String message = ex.getReason() != null && !ex.getReason().isBlank()
				? ex.getReason()
				: defaultMessageFor(status);
		if (status.is5xxServerError()) {
			log.error("Server error {} at {}: {}", status.value(), request.getRequestURI(), message, ex);
		} else {
			log.warn("Client error {} at {}: {}", status.value(), request.getRequestURI(), message);
		}
		return buildErrorResponse(status, message, request.getRequestURI(), request);
	}

	@ExceptionHandler({
			IllegalArgumentException.class,
			MethodArgumentTypeMismatchException.class,
			MissingServletRequestParameterException.class
	})
	public Object handleBadRequest(Exception ex, HttpServletRequest request) {
		String message = ex.getMessage() != null && !ex.getMessage().isBlank()
				? ex.getMessage()
				: "The request parameters are invalid.";
		log.warn("Bad request at {}: {}", request.getRequestURI(), message);
		return buildErrorResponse(HttpStatus.BAD_REQUEST, message, request.getRequestURI(), request);
	}

	@ExceptionHandler(NoSuchElementException.class)
	public Object handleNoSuchElement(NoSuchElementException ex, HttpServletRequest request) {
		String message = ex.getMessage() != null && !ex.getMessage().isBlank()
				? ex.getMessage()
				: "The requested item does not exist.";
		log.warn("Element not found at {}: {}", request.getRequestURI(), message);
		return buildErrorResponse(HttpStatus.NOT_FOUND, message, request.getRequestURI(), request);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public Object handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
		log.warn("Method not allowed at {}: {}", request.getRequestURI(), ex.getMessage());
		return buildErrorResponse(
				HttpStatus.METHOD_NOT_ALLOWED,
				"HTTP method " + ex.getMethod() + " is not supported for this endpoint.",
				request.getRequestURI(),
				request);
	}

	@ExceptionHandler(Exception.class)
	public Object handleUnexpected(Exception ex, HttpServletRequest request) {
		log.error("Unhandled exception at {}: {}", request.getRequestURI(), ex.getMessage(), ex);
		return buildErrorResponse(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"An unexpected server error occurred. Please check the application logs for details.",
				request.getRequestURI(),
				request);
	}

	static Object buildErrorResponse(
			HttpStatusCode statusCode,
			String message,
			@Nullable String requestPath,
			HttpServletRequest request) {
		int code = statusCode.value();
		HttpStatus resolved = HttpStatus.resolve(code);
		String reasonPhrase = resolved != null ? resolved.getReasonPhrase() : "Error";
		String safePath = requestPath != null && !requestPath.isBlank() ? requestPath : request.getRequestURI();
		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());

		if (wantsJson(request, safePath)) {
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("timestamp", now.toString());
			body.put("status", code);
			body.put("error", reasonPhrase);
			body.put("message", message);
			body.put("path", safePath);
			return ResponseEntity.status(statusCode)
					.contentType(MediaType.APPLICATION_JSON)
					.body(body);
		}

		ModelAndView mav = new ModelAndView("error");
		mav.setStatus(statusCode);
		mav.addObject("statusCode", code);
		mav.addObject("errorTitle", reasonPhrase);
		mav.addObject("errorMessage", message);
		mav.addObject("requestPath", safePath);
		mav.addObject("timestamp", now.format(TS_FMT));
		return mav;
	}

	static boolean wantsJson(HttpServletRequest request, @Nullable String path) {
		String uri = path != null ? path : "";
		if (uri.startsWith("/api/")
				|| uri.startsWith("/calendar/api/")
				|| uri.startsWith("/accounting/api/")
				|| uri.equals("/chat/message")
				|| uri.equals("/chat/reset")) {
			return true;
		}
		String accept = request.getHeader("Accept");
		if (accept != null) {
			String lower = accept.toLowerCase(Locale.ROOT);
			return lower.contains("application/json") && !lower.contains("text/html");
		}
		return false;
	}

	static String defaultMessageFor(HttpStatusCode statusCode) {
		return switch (statusCode.value()) {
			case 400 -> "The request could not be understood or was missing required parameters.";
			case 401 -> "Authentication is required to access this resource.";
			case 403 -> "You do not have permission to access this resource.";
			case 404 -> "The requested page or resource could not be found.";
			case 405 -> "The HTTP method used is not supported for this endpoint.";
			default -> "An unexpected error occurred while processing your request.";
		};
	}
}
