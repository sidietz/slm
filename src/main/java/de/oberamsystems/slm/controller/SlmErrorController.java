package de.oberamsystems.slm.controller;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class SlmErrorController implements ErrorController {

	@RequestMapping("/error")
	public Object handleError(HttpServletRequest request) {
		HttpStatusCode status = resolveStatus(request);
		@Nullable Object pathAttr = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
		String path = pathAttr != null ? pathAttr.toString() : request.getRequestURI();

		@Nullable Object msgAttr = request.getAttribute(RequestDispatcher.ERROR_MESSAGE);
		String rawMsg = msgAttr != null ? msgAttr.toString().trim() : "";
		String message = !rawMsg.isEmpty() && !status.is5xxServerError()
				? rawMsg
				: GlobalExceptionHandler.defaultMessageFor(status);

		return GlobalExceptionHandler.buildErrorResponse(status, message, path, request);
	}

	private static HttpStatusCode resolveStatus(HttpServletRequest request) {
		@Nullable Object statusAttr = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
		if (statusAttr instanceof Integer code) {
			HttpStatus resolved = HttpStatus.resolve(code);
			if (resolved != null) {
				return resolved;
			}
		} else if (statusAttr != null) {
			try {
				int code = Integer.parseInt(statusAttr.toString());
				HttpStatus resolved = HttpStatus.resolve(code);
				if (resolved != null) {
					return resolved;
				}
			} catch (NumberFormatException ignored) {
				// Fall back to 500
			}
		}
		return HttpStatus.INTERNAL_SERVER_ERROR;
	}
}
