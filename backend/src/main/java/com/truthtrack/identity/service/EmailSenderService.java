package com.truthtrack.identity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailSenderService {

    private static final Logger log = LoggerFactory.getLogger(EmailSenderService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String fromEmail;
    private final String mailPassword;

    public EmailSenderService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${spring.mail.username:}") String fromEmail,
            @Value("${spring.mail.password:}") String mailPassword) {
        this.mailSenderProvider = mailSenderProvider;
        this.fromEmail = fromEmail == null ? "" : fromEmail.trim();
        this.mailPassword = mailPassword == null ? "" : mailPassword.trim();
    }

    public void sendOtpEmail(String toEmail, String purpose, String code, int expiryMinutes) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();

        if (mailSender == null || fromEmail.isBlank() || mailPassword.isBlank()) {
            log.info(
                    "\n==================================================\n"
                            + "[TruthTrack OTP - Local Console Fallback (SMTP not set)]\n"
                            + "To: {} | Purpose: {}\n"
                            + "6-Digit Code: {} (expires in {} minutes)\n"
                            + "==================================================",
                    toEmail,
                    purpose,
                    code,
                    expiryMinutes
            );
            return;
        }

        String subject = "EMAIL_VERIFICATION".equals(purpose)
                ? "TruthTrack — Verify your email address"
                : "TruthTrack — Password reset code";

        String body = "EMAIL_VERIFICATION".equals(purpose)
                ? "Welcome to TruthTrack!\n\nYour 6-digit email verification code is: " + code
                + "\n\nThis code expires in " + expiryMinutes + " minutes."
                + "\nIf you did not create a TruthTrack account, you can ignore this email."
                : "You requested a TruthTrack password reset.\n\nYour 6-digit reset code is: " + code
                + "\n\nThis code expires in " + expiryMinutes + " minutes."
                + "\nIf you did not request this, you can ignore this email.";

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromEmail);
        message.setTo(toEmail);
        message.setSubject(subject);
        message.setText(body);

        mailSender.send(message);
        log.info("Sent {} OTP email to {}", purpose, toEmail);
    }
}
