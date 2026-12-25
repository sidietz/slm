package de.oberamsystems.slm.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.model.AccountingBankImportRule;
import de.oberamsystems.slm.model.AccountingBankImportRuleRepository;

@Service
public class AccountingBankImportRuleService {

	private static final Logger log = LoggerFactory.getLogger(AccountingBankImportRuleService.class);

	public record RuleMatch(UUID accountId, String ruleName) {
	}

	private final AccountingBankImportRuleRepository ruleRepo;

	public AccountingBankImportRuleService(AccountingBankImportRuleRepository ruleRepo) {
		this.ruleRepo = ruleRepo;
	}

	public List<AccountingBankImportRule> listAll() {
		return ruleRepo.findAllByOrderByPriorityAscNameAsc();
	}

	public List<AccountingBankImportRule> listActive() {
		return ruleRepo.findByActiveTrueOrderByPriorityAscNameAsc();
	}

	@Transactional
	public AccountingBankImportRule createRule(
			String name,
			String pattern,
			@Nullable String matchType,
			@Nullable String direction,
			String targetAccountFullName,
			@Nullable Integer priority) {

		String cleanName = name.trim();
		String cleanPattern = pattern.trim();
		String cleanTarget = targetAccountFullName.trim();
		if (cleanName.isEmpty()) {
			throw new IllegalArgumentException("Rule name is required.");
		}
		if (cleanPattern.isEmpty()) {
			throw new IllegalArgumentException("Match pattern is required.");
		}
		if (cleanTarget.isEmpty()) {
			throw new IllegalArgumentException("Target account full name is required.");
		}

		String normMatchType = (matchType != null && !matchType.isBlank())
				? matchType.trim().toUpperCase(Locale.ROOT)
				: "CONTAINS";
		if (!normMatchType.equals("CONTAINS") && !normMatchType.equals("REGEX")) {
			throw new IllegalArgumentException("Unsupported matchType: " + matchType + " (use CONTAINS or REGEX).");
		}
		if ("REGEX".equals(normMatchType)) {
			try {
				Pattern.compile(cleanPattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
			} catch (PatternSyntaxException ex) {
				throw new IllegalArgumentException("Invalid regular expression pattern: " + ex.getDescription());
			}
		}

		String normDirection = (direction != null && !direction.isBlank())
				? direction.trim().toUpperCase(Locale.ROOT)
				: "ANY";
		if (!normDirection.equals("ANY") && !normDirection.equals("EXPENSE") && !normDirection.equals("INCOME")) {
			throw new IllegalArgumentException("Unsupported direction: " + direction + " (use ANY, EXPENSE, or INCOME).");
		}

		AccountingBankImportRule rule = new AccountingBankImportRule();
		rule.setName(cleanName);
		rule.setPattern(cleanPattern);
		rule.setMatchType(normMatchType);
		rule.setDirection(normDirection);
		rule.setTargetAccountFullName(cleanTarget);
		rule.setPriority(priority != null ? priority : 100);
		rule.setActive(true);
		return ruleRepo.save(rule);
	}

	@Transactional
	public AccountingBankImportRule toggleActive(UUID ruleId) {
		AccountingBankImportRule rule = ruleRepo.findById(ruleId)
				.orElseThrow(() -> new IllegalArgumentException("Bank import rule not found: " + ruleId));
		rule.setActive(!rule.isActive());
		return ruleRepo.save(rule);
	}

	@Transactional
	public void deleteRule(UUID ruleId) {
		if (!ruleRepo.existsById(ruleId)) {
			throw new IllegalArgumentException("Bank import rule not found: " + ruleId);
		}
		ruleRepo.deleteById(ruleId);
	}

	public @Nullable RuleMatch matchFirst(
			List<AccountingBankImportRule> activeRules,
			String description,
			@Nullable String memo,
			BigDecimal amount,
			Map<String, UUID> accountIdsByFullNameLower) {
		if (activeRules.isEmpty()) {
			return null;
		}
		String haystack = (description + " " + (memo != null ? memo : "")).trim();
		String haystackLower = haystack.toLowerCase(Locale.ROOT);

		for (AccountingBankImportRule rule : activeRules) {
			if (!matchesDirection(rule.getDirection(), amount)) {
				continue;
			}
			UUID accountId = accountIdsByFullNameLower.get(rule.getTargetAccountFullName().trim().toLowerCase(Locale.ROOT));
			if (accountId == null) {
				continue;
			}
			if (matchesPattern(rule, haystack, haystackLower)) {
				return new RuleMatch(accountId, rule.getName());
			}
		}
		return null;
	}

	private static boolean matchesDirection(String direction, BigDecimal amount) {
		if ("EXPENSE".equalsIgnoreCase(direction)) {
			return amount.signum() < 0;
		}
		if ("INCOME".equalsIgnoreCase(direction)) {
			return amount.signum() > 0;
		}
		return true;
	}

	private static boolean matchesPattern(AccountingBankImportRule rule, String haystack, String haystackLower) {
		String pat = rule.getPattern();
		if ("REGEX".equalsIgnoreCase(rule.getMatchType())) {
			try {
				return Pattern.compile(pat, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
						.matcher(haystack)
						.find();
			} catch (PatternSyntaxException ex) {
				log.warn("Skipping invalid regex bank import rule '{}': {}", rule.getName(), ex.getMessage());
				return false;
			}
		}
		return haystackLower.contains(pat.toLowerCase(Locale.ROOT));
	}
}
