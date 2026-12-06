package com.truthtrack.identity.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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
    private static final URI BREVO_API_URI = URI.create("https://api.brevo.com/v3/smtp/email");

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String fromEmail;
    private final String mailPassword;
    private final String brevoApiKey;

    public EmailSenderService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectMapper objectMapper,
            @Value("${spring.mail.username:}") String fromEmail,
            @Value("${spring.mail.password:}") String mailPassword,
            @Value("${BREVO_API_KEY:}") String brevoApiKey) {
        this.mailSenderProvider = mailSenderProvider;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.fromEmail = fromEmail == null ? "" : fromEmail.trim();
        this.mailPassword = mailPassword == null ? "" : mailPassword.trim();
        this.brevoApiKey = brevoApiKey == null ? "" : brevoApiKey.trim();
    }

    public void sendOtpEmail(String toEmail, String purpose, String code, int expiryMinutes) {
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

        if (!brevoApiKey.isBlank() && !fromEmail.isBlank()) {
            sendViaBrevoHttps(toEmail, subject, body, purpose);
            return;
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || fromEmail.isBlank() || mailPassword.isBlank()) {
            log.info(
                    "\n========================================\n"
                            + "[TruthTrack OTP - Local Console Fallback (SMTP not set)]\n"
                            + "To: {} | Purpose: {}\n"
                            + "6-Digit Code: {} (expires in {} minutes)\n"
                            + "========================================",
                    toEmail,
                    purpose,
                    code,
                    expiryMinutes
            );
            return;
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromEmail);
        message.setTo(toEmail);
        message.setSubject(subject);
        message.setText(body);

        mailSender.send(message);
        log.info("Sent {} OTP email via SMTP to {}", purpose, toEmail);
    }

    private void sendViaBrevoHttps(String toEmail, String subject, String body, String purpose) {
        try {
            Map<String, Object> payload = Map.of(
                    "sender", Map.of("name", "TruthTrack", "email", fromEmail),
                    "to", List.of(Map.of("email", toEmail)),
                    "subject", subject,
                    "textContent", body
            );

            HttpRequest request = HttpRequest.newBuilder(BREVO_API_URI)
                    .timeout(Duration.ofSeconds(15))
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("api-key", brevoApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Sent {} OTP email via Brevo HTTPS API to {}", purpose, toEmail);
                return;
            }
            throw new IllegalStateException("Brevo API returned HTTP " + response.statusCode() + ": " + response.body());
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to send OTP email via Brevo HTTPS API: " + ex.getMessage(), ex);
        }
    }
}
