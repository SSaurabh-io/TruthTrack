package com.truthtrack.identity.controller;

import com.truthtrack.identity.dto.LoginRequest;
import com.truthtrack.identity.dto.RegisterRequest;
import com.truthtrack.identity.dto.UserResponse;
import com.truthtrack.identity.entity.User;
import com.truthtrack.identity.service.AuthVerificationService;
import com.truthtrack.identity.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserService userService;
    private final AuthVerificationService authVerificationService;
    private final AuthenticationManager authenticationManager;

    private final SecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public AuthController(
            UserService userService,
            AuthVerificationService authVerificationService,
            AuthenticationManager authenticationManager) {
        this.userService = userService;
        this.authVerificationService = authVerificationService;
        this.authenticationManager = authenticationManager;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(
            @Valid @RequestBody RegisterRequest request) {

        User user = userService.registerUser(
                request.name(),
                request.email(),
                request.password()
        );

        authVerificationService.issueEmailVerificationCode(user);

        UserResponse response = new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getStatus(),
                user.getCreatedAt()
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/verify-email")
    public ResponseEntity<MessageResponse> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest request) {

        authVerificationService.verifyEmail(request.email(), request.code());
        return ResponseEntity.ok(new MessageResponse(
                "Email verified successfully. You can now sign in."
        ));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<MessageResponse> resendVerification(
            @Valid @RequestBody EmailOnlyRequest request) {

        authVerificationService.resendEmailVerificationCode(request.email());
        return ResponseEntity.ok(new MessageResponse(
                "If your account is unverified, a new 6-digit code has been sent."
        ));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody EmailOnlyRequest request) {

        authVerificationService.requestPasswordReset(request.email());
        return ResponseEntity.ok(new MessageResponse(
                "If that email is registered, a 6-digit reset code has been sent."
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<MessageResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {

        authVerificationService.resetPassword(
                request.email(),
                request.code(),
                request.newPassword()
        );
        return ResponseEntity.ok(new MessageResponse(
                "Password updated successfully. You can now sign in."
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            UsernamePasswordAuthenticationToken.unauthenticated(
                                    request.email(),
                                    request.password()
                            )
                    );

            User user = userService.getUserByEmail(authentication.getName());
            if (!user.isEmailVerified()) {
                SecurityContextHolder.clearContext();
                return ResponseEntity
                        .status(HttpStatus.FORBIDDEN)
                        .body("Email not verified. Please enter the 6-digit OTP code first.");
            }

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);

            securityContextRepository.saveContext(
                    context,
                    httpRequest,
                    httpResponse
            );

            return ResponseEntity.ok().build();

        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();

            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body("Invalid email or password");
        }
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());

        UserResponse response = new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getStatus(),
                user.getCreatedAt()
        );

        return ResponseEntity.ok(response);
    }

    public record MessageResponse(String message) {
    }

    public record EmailOnlyRequest(
            @NotBlank @Email String email
    ) {
    }

    public record VerifyEmailRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 6) String code
    ) {
    }

    public record ResetPasswordRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 6) String code,
            @NotBlank @Size(min = 8, max = 72) String newPassword
    ) {
    }
}
