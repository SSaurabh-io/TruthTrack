package com.truthtrack.identity.service;

import com.truthtrack.identity.entity.User;
import com.truthtrack.identity.repository.UserRepository;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthVerificationService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int OTP_EXPIRY_MINUTES = 10;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final EmailSenderService emailSenderService;

    public AuthVerificationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            EmailSenderService emailSenderService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.emailSenderService = emailSenderService;
    }

    @Transactional
    public void issueEmailVerificationCode(User user) {
        createAndSendOtp(user, "EMAIL_VERIFICATION");
    }

    @Transactional
    public void resendEmailVerificationCode(String email) {
        userRepository.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            if (!user.isEmailVerified()) {
                createAndSendOtp(user, "EMAIL_VERIFICATION");
            }
        });
    }

    @Transactional
    public void verifyEmail(String email, String rawCode) {
        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid or expired verification code"));

        consumeValidOtp(user.getId(), "EMAIL_VERIFICATION", rawCode);

        user.setEmailVerified(true);
        userRepository.save(user);
    }

    @Transactional
    public void requestPasswordReset(String email) {
        userRepository.findByEmailIgnoreCase(email.trim())
                .ifPresent(user -> createAndSendOtp(user, "PASSWORD_RESET"));
    }

    @Transactional
    public void resetPassword(String email, String rawCode, String newPassword) {
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Password must be between 8 and 72 characters");
        }

        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid or expired reset code"));

        consumeValidOtp(user.getId(), "PASSWORD_RESET", rawCode);

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setEmailVerified(true);
        userRepository.save(user);
    }

    private void createAndSendOtp(User user, String purpose) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String codeHash = passwordEncoder.encode(code);
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(OTP_EXPIRY_MINUTES);

        jdbcTemplate.update(
                """
                INSERT INTO auth_verification_codes (user_id, purpose, code_hash, expires_at)
                VALUES (?, ?, ?, ?)
                """,
                user.getId(),
                purpose,
                codeHash,
                expiresAt
        );

        emailSenderService.sendOtpEmail(user.getEmail(), purpose, code, OTP_EXPIRY_MINUTES);
    }

    private void consumeValidOtp(long userId, String purpose, String rawCode) {
        if (rawCode == null || rawCode.trim().length() != 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please enter a valid 6-digit code");
        }

        List<OtpRow> rows = jdbcTemplate.query(
                """
                SELECT id, code_hash, expires_at
                FROM auth_verification_codes
                WHERE user_id = ?
                  AND purpose = ?
                  AND used_at IS NULL
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """,
                (rs, rowNum) -> new OtpRow(
                        rs.getLong("id"),
                        rs.getString("code_hash"),
                        rs.getObject("expires_at", OffsetDateTime.class)
                ),
                userId,
                purpose
        );

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired code");
        }

        OtpRow latest = rows.get(0);
        if (latest.expiresAt().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This code has expired. Please request a new one.");
        }

        if (!passwordEncoder.matches(rawCode.trim(), latest.codeHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        jdbcTemplate.update(
                "UPDATE auth_verification_codes SET used_at = CURRENT_TIMESTAMP WHERE id = ?",
                latest.id()
        );
    }

    private record OtpRow(long id, String codeHash, OffsetDateTime expiresAt) {
    }
}
