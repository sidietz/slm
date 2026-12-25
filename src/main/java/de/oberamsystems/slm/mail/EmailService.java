package de.oberamsystems.slm.mail;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import de.oberamsystems.slm.model.CalendarEvent;
import de.oberamsystems.slm.service.DailyBriefingService.DailyBriefing;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

@Service
public class EmailService {

	private static final Logger log = LoggerFactory.getLogger(EmailService.class);

	@Autowired
	private JavaMailSender mailSender;

	@Autowired
	private EmailServiceConfig emailServiceConfig;

	@Autowired
	TemplateEngine templateEngine;

	public void sendEmail(String subject, String body) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(emailServiceConfig.getFrom());
		message.setTo(emailServiceConfig.getTo());
		message.setSubject(subject);
		message.setText(body);

		mailSender.send(message);
	}

	public void sendHtmlEmail(String subject, List<CalendarEvent> events) {
		Context ctx = new Context();
		ctx.setVariable("events", events);
		sendRenderedHtmlEmail(subject, "mail/default.html", ctx);
	}

	public void sendDailyBriefingEmail(String subject, DailyBriefing briefing) {
		Context ctx = new Context();
		ctx.setVariable("briefing", briefing);
		sendRenderedHtmlEmail(subject, "mail/briefing.html", ctx);
	}

	private void sendRenderedHtmlEmail(String subject, String templateName, Context ctx) {
		MimeMessage mimeMessage = mailSender.createMimeMessage();
		MimeMessageHelper message = new MimeMessageHelper(mimeMessage, "UTF-8");
		try {
			message.setFrom(emailServiceConfig.getFrom());
			message.setTo(emailServiceConfig.getTo());
			message.setSubject(subject);
			String htmlContent = this.templateEngine.process(templateName, ctx);
			message.setText(htmlContent, true);
			mailSender.send(mimeMessage);
		} catch (MessagingException e) {
			log.error("Failed to send HTML email '{}': {}", subject, e.getMessage(), e);
		}
	}
}
