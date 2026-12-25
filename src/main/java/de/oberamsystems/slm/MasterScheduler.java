package de.oberamsystems.slm;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.mail.EmailService;
import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.model.CalendarEventRepository;
import de.oberamsystems.slm.service.AccountingScheduledService;
import de.oberamsystems.slm.service.DailyBriefingService;
import de.oberamsystems.slm.service.DailyBriefingService.DailyBriefing;

@Component
@EnableScheduling
public class MasterScheduler {

	private static final Logger log = LoggerFactory.getLogger(MasterScheduler.class);

	@Autowired
	private CalendarEventRepository repo;

	@Autowired
	private EmailService mailer;

	@Autowired(required = false)
	private @Nullable AccountingScheduledService accountingScheduledService;

	@Autowired(required = false)
	private @Nullable DailyBriefingService dailyBriefingService;

	@Scheduled(cron = "0 0 6 * * *")
	public int scheduleTest() {
		int autoPostedCount = 0;
		if (accountingScheduledService != null) {
			try {
				var autoPosted = accountingScheduledService.postDueAutoSchedules();
				autoPostedCount = autoPosted.size();
				if (autoPostedCount > 0) {
					log.info("Auto-posted {} due scheduled accounting transaction(s).", autoPostedCount);
				}
			} catch (Exception ex) {
				log.warn("Failed to run scheduled accounting auto-post: {}", ex.getMessage());
			}
		}

		if (dailyBriefingService != null) {
			LocalDate today = LocalDate.now(TimeZoneConfig.getZoneId());
			DailyBriefing briefing = dailyBriefingService.buildForDate(today, autoPostedCount);
			if (briefing.hasActionableItems()) {
				String subject = "[SLM] 📅 Daily Briefing — "
						+ today.format(DateTimeFormatter.ofPattern("E, dd.MM.yyyy"));
				mailer.sendDailyBriefingEmail(subject, briefing);
			}
			return 0;
		}

		OffsetDateTime now = OffsetDateTime.now(TimeZoneConfig.getZoneId());
		List<CalendarEvent> events = repo.findByStartBetween(now, now.plusDays(1));
		log.debug("{} events sent via email", events.size());
		sendNrMail(events);
		return 0;
	}

	private void sendNrMail(List<CalendarEvent> nrs) {
		if (nrs.isEmpty()) {
			return;
		}
		String subject = "[SLM] 📅 upcoming events on "
				+ OffsetDateTime.now(TimeZoneConfig.getZoneId()).format(DateTimeFormatter.ofPattern("E, dd.MM.yyy"));
		mailer.sendHtmlEmail(subject, nrs);
	}
}
