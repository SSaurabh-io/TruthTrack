package com.truthtrack.identity.service;

import com.truthtrack.identity.entity.User;
import com.truthtrack.identity.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

@Component
public class GoogleOAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CustomUserDetailsService userDetailsService;
    private final String frontendOrigin;

    private final SecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public GoogleOAuth2SuccessHandler(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            CustomUserDetailsService userDetailsService,
            @Value("${app.cors.allowed-origin:http://localhost:5174}") String frontendOrigin) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userDetailsService = userDetailsService;
        this.frontendOrigin = frontendOrigin;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {

        OAuth2User oauthUser = (OAuth2User) authentication.getPrincipal();
        String email = oauthUser.getAttribute("email");
        String name = oauthUser.getAttribute("name");
        String sub = oauthUser.getAttribute("sub");

        if (email == null || email.isBlank()) {
            response.sendRedirect(frontendOrigin + "/?authError=google_email_missing");
            return;
        }

        String rawName = (name == null || name.isBlank()) ? email.split("@")[0] : name.trim();
        final String displayName = rawName.length() > 120 ? rawName.substring(0, 120) : rawName;

        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseGet(() -> {
                    User created = new User(
                            displayName,
                            email.trim().toLowerCase(),
                            passwordEncoder.encode(UUID.randomUUID().toString())
                    );
                    created.setEmailVerified(true);
                    created.setAuthProvider("GOOGLE");
                    created.setGoogleSub(sub);
                    return userRepository.save(created);
                });

        boolean changed = false;
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            changed = true;
        }
        if (sub != null && !sub.isBlank() && user.getGoogleSub() == null) {
            user.setGoogleSub(sub);
            changed = true;
        }
        if (changed) {
            userRepository.save(user);
        }

        UserDetails userDetails = userDetailsService.loadUserByUsername(user.getEmail());
        UsernamePasswordAuthenticationToken sessionAuth =
                new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(sessionAuth);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        response.sendRedirect(frontendOrigin + "/");
    }
}
