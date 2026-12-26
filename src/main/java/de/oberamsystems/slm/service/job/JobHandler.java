package de.oberamsystems.slm.service.job;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import de.oberamsystems.slm.model.Job;

/**
 * Extensible SPI for polymorphic {@link Job} subclasses (ADR 055).
 * Implementations run {@link #execute(UUID)} outside any database transaction so
 * long-running LLM or OCR calls never hold JDBC connections open.
 */
public interface JobHandler<T extends Job> {

	record JobOutcome(@Nullable String message, @Nullable Integer progressPercent) {
		public static JobOutcome completed(@Nullable String message) {
			return new JobOutcome(message, 100);
		}
	}

	Class<T> getJobClass();

	String getJobType();

	JobOutcome execute(UUID jobId) throws Exception;

	default void onFailed(UUID jobId, String errorMessage) {
		// Optional subclass cleanup hook
	}

	default @Nullable String resolveResultUrl(T job) {
		return null;
	}
}
