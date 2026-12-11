package de.oberamsystems.slm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "slm.chat")
public class ChatProperties {

	private int contextWindowTokens = 100_000;

	private int systemPromptReserveTokens = 12_000;

	public int getContextWindowTokens() {
		return contextWindowTokens;
	}

	public void setContextWindowTokens(int contextWindowTokens) {
		this.contextWindowTokens = contextWindowTokens;
	}

	public int getSystemPromptReserveTokens() {
		return systemPromptReserveTokens;
	}

	public void setSystemPromptReserveTokens(int systemPromptReserveTokens) {
		this.systemPromptReserveTokens = systemPromptReserveTokens;
	}

	public int getHistoryTokenBudget() {
		return Math.max(1024, contextWindowTokens - systemPromptReserveTokens);
	}
}
