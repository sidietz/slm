package de.oberamsystems.slm.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.NoSuchElementException;

import jakarta.servlet.RequestDispatcher;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

class GlobalExceptionHandlerTest {

	private MockMvc mockMvc;

	@Controller
	static class FailingTestController {
		@GetMapping("/test/bad-request")
		String badRequest() {
			throw new IllegalArgumentException("Invalid parameter value");
		}

		@GetMapping("/test/not-found")
		String notFound() {
			throw new NoSuchElementException("Record not found");
		}

		@GetMapping("/test/status")
		String customStatus() {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
		}

		@GetMapping("/test/boom")
		String boom() {
			throw new RuntimeException("Sensitive internal database detail");
		}

		@GetMapping("/api/test/bad-request")
		String apiBadRequest() {
			throw new IllegalArgumentException("Bad API input");
		}

		@GetMapping("/api/test/boom")
		String apiBoom() {
			throw new RuntimeException("Sensitive internal stack detail");
		}
	}

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.standaloneSetup(new FailingTestController(), new SlmErrorController())
				.setControllerAdvice(new GlobalExceptionHandler())
				.setViewResolvers(new InternalResourceViewResolver("/templates/", ".html"))
				.build();
	}

	@Test
	void htmlRequestsRenderErrorViewWithoutLeakingInternalStackDetails() throws Exception {
		mockMvc.perform(get("/test/bad-request").accept(MediaType.TEXT_HTML))
				.andExpect(status().isBadRequest())
				.andExpect(view().name("error"))
				.andExpect(model().attribute("statusCode", 400))
				.andExpect(model().attribute("errorTitle", "Bad Request"))
				.andExpect(model().attribute("errorMessage", "Invalid parameter value"))
				.andExpect(model().attribute("requestPath", "/test/bad-request"));

		mockMvc.perform(get("/test/not-found").accept(MediaType.TEXT_HTML))
				.andExpect(status().isNotFound())
				.andExpect(view().name("error"))
				.andExpect(model().attribute("statusCode", 404));

		mockMvc.perform(get("/test/status").accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden())
				.andExpect(view().name("error"))
				.andExpect(model().attribute("statusCode", 403))
				.andExpect(model().attribute("errorMessage", "Access denied"));

		mockMvc.perform(get("/test/boom").accept(MediaType.TEXT_HTML))
				.andExpect(status().isInternalServerError())
				.andExpect(view().name("error"))
				.andExpect(model().attribute("statusCode", 500))
				.andExpect(model().attribute("errorMessage",
						"An unexpected server error occurred. Please check the application logs for details."));
	}

	@Test
	void apiAndJsonRequestsReturnStructuredJsonErrorPayload() throws Exception {
		mockMvc.perform(get("/api/test/bad-request"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.message").value("Bad API input"))
				.andExpect(jsonPath("$.path").value("/api/test/bad-request"))
				.andExpect(jsonPath("$.timestamp").isNotEmpty());

		mockMvc.perform(get("/api/test/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(500))
				.andExpect(jsonPath("$.error").value("Internal Server Error"))
				.andExpect(jsonPath("$.message").value(
						"An unexpected server error occurred. Please check the application logs for details."));

		mockMvc.perform(get("/test/not-found").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void errorControllerHandlesDispatchedServletErrors() throws Exception {
		mockMvc.perform(get("/error")
						.requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
						.requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/does-not-exist")
						.accept(MediaType.TEXT_HTML))
				.andExpect(status().isNotFound())
				.andExpect(view().name("error"))
				.andExpect(model().attribute("statusCode", 404))
				.andExpect(model().attribute("requestPath", "/does-not-exist"));

		mockMvc.perform(get("/error")
						.requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403)
						.requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/secret")
						.accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.path").value("/api/secret"));
	}
}
