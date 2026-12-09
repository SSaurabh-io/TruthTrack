package com.truthtrack.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.truthtrack.identity.dto.UserResponse;
import com.truthtrack.identity.entity.User;
import com.truthtrack.identity.enums.UserStatus;
import com.truthtrack.identity.repository.UserRepository;
import com.truthtrack.investigation.entity.Investigation;
import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.InvestigationStatus;
import com.truthtrack.investigation.enums.ResearchDepth;
import com.truthtrack.investigation.repository.InvestigationRepository;
import com.truthtrack.investigation.service.InvestigationService;
import com.truthtrack.research.EvidencePersistenceRepository;
import com.truthtrack.research.VerificationReportResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class DemoAuthController {

    private static final String DEMO_EMAIL = "demo@truthtrack.app";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final InvestigationService investigationService;
    private final InvestigationRepository investigationRepository;
    private final EvidencePersistenceRepository evidenceRepository;
    private final ObjectMapper objectMapper;
    private final SecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public DemoAuthController(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            InvestigationService investigationService,
            InvestigationRepository investigationRepository,
            EvidencePersistenceRepository evidenceRepository,
            ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.investigationService = investigationService;
        this.investigationRepository = investigationRepository;
        this.evidenceRepository = evidenceRepository;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/demo")
    public ResponseEntity<UserResponse> loginDemo(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        User demoUser = userRepository.findByEmailIgnoreCase(DEMO_EMAIL).orElseGet(() -> {
            User created = new User(
                    "Demo Reviewer",
                    DEMO_EMAIL,
                    passwordEncoder.encode(UUID.randomUUID().toString())
            );
            created.setStatus(UserStatus.ACTIVE);
            created.setEmailVerified(true);
            return userRepository.save(created);
        });

        seedDemoReportsIfEmpty(demoUser);

        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(
                demoUser.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        return ResponseEntity.ok(new UserResponse(
                demoUser.getId(),
                demoUser.getName(),
                demoUser.getEmail(),
                demoUser.getStatus(),
                demoUser.getCreatedAt()
        ));
    }

    private void seedDemoReportsIfEmpty(User demoUser) {
        if (!investigationService.getUserInvestigations(demoUser).isEmpty()) {
            return;
        }
        try {
            // Sample 1: SUPPORTED (Java 21 Virtual Threads)
            String q1 = "Java 21 introduced virtual threads as a final feature";
            Investigation inv1 = investigationService.createInvestigation(
                    demoUser, q1, q1, InvestigationCategory.GENERAL, ResearchDepth.STANDARD
            );
            inv1.setStatus(InvestigationStatus.COMPLETED);
            investigationRepository.save(inv1);

            VerificationReportResponse r1 = new VerificationReportResponse(
                    inv1.getId(),
                    q1,
                    InvestigationStatus.COMPLETED,
                    "SUPPORTED",
                    "Virtual threads were finalized as a permanent feature in JDK 21 (September 2023) under JEP 444 after previewing in Java 19 and 20.",
                    "OpenJDK JEP 444 and Oracle's official Java 21 documentation confirm that virtual threads graduated from preview to a final, production feature in Java 21.",
                    "No material uncertainty; primary OpenJDK and Oracle specifications directly confirm the claim.",
                    null,
                    "gemini-3.5-flash-lite",
                    OffsetDateTime.now(),
                    List.of("Java 21 virtual threads JEP 444 final feature"),
                    List.of(
                            new VerificationReportResponse.EvidenceCitation(
                                    1001L,
                                    "JEP 444: Virtual Threads",
                                    "https://openjdk.org/jeps/444",
                                    "OpenJDK",
                                    null,
                                    "Introduce virtual threads to the Java Platform. Virtual threads are lightweight threads that dramatically reduce the effort of writing, maintaining, and observing high-throughput concurrent applications. Delivered in JDK 21.",
                                    "Introduce virtual threads to the Java Platform... Delivered in JDK 21.",
                                    "SUPPORTS",
                                    0.99,
                                    "Official OpenJDK JEP 444 confirms virtual threads were delivered as a final feature in JDK 21."
                            )
                    ),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(
                            new VerificationReportResponse.SourceSummary(
                                    101L,
                                    "JEP 444: Virtual Threads",
                                    "https://openjdk.org/jeps/444",
                                    "OpenJDK",
                                    "TAVILY_WEB"
                            )
                    )
            );
            evidenceRepository.saveAnalysis(
                    inv1.getId(), "gemini-3.5-flash-lite", "demo-seed-v1", "SUPPORTED",
                    objectMapper.writeValueAsString(r1)
            );

            // Sample 2: CONTRADICTED (Great Wall from the Moon)
            String q2 = "The Great Wall of China is visible from the Moon with the naked eye";
            Investigation inv2 = investigationService.createInvestigation(
                    demoUser, q2, q2, InvestigationCategory.GENERAL, ResearchDepth.STANDARD
            );
            inv2.setStatus(InvestigationStatus.COMPLETED);
            investigationRepository.save(inv2);

            VerificationReportResponse r2 = new VerificationReportResponse(
                    inv2.getId(),
                    q2,
                    InvestigationStatus.COMPLETED,
                    "CONTRADICTED",
                    "The Great Wall of China is not visible from the Moon with the naked eye; NASA and Apollo astronauts explicitly debunk this myth.",
                    "NASA states that the Great Wall is barely distinguishable even from low Earth orbit without optical aid, and completely invisible from the Moon.",
                    "Consensus across space agencies and astronauts is unanimous.",
                    null,
                    "gemini-3.5-flash-lite",
                    OffsetDateTime.now(),
                    List.of("Great Wall of China visible from Moon naked eye NASA"),
                    List.of(),
                    List.of(
                            new VerificationReportResponse.EvidenceCitation(
                                    1002L,
                                    "China's Wall Less Great in View from Space",
                                    "https://www.nasa.gov/vision/space/workinginspace/great_wall.html",
                                    "NASA",
                                    null,
                                    "The Great Wall of China, frequently billed as the only man-made object visible from space, generally isn't visible to the unaided eye from low Earth orbit, and certainly not from the Moon.",
                                    "generally isn't visible to the unaided eye from low Earth orbit, and certainly not from the Moon.",
                                    "CONTRADICTS",
                                    0.99,
                                    "NASA directly contradicts the claim that the Great Wall can be seen from the Moon with the naked eye."
                            )
                    ),
                    List.of(),
                    List.of(),
                    List.of(
                            new VerificationReportResponse.SourceSummary(
                                    102L,
                                    "China's Wall Less Great in View from Space",
                                    "https://www.nasa.gov/vision/space/workinginspace/great_wall.html",
                                    "NASA",
                                    "TAVILY_WEB"
                            )
                    )
            );
            evidenceRepository.saveAnalysis(
                    inv2.getId(), "gemini-3.5-flash-lite", "demo-seed-v1", "CONTRADICTED",
                    objectMapper.writeValueAsString(r2)
            );
        } catch (Exception ignored) {
            // Demo user still signs in cleanly even if seeding is skipped
        }
    }
}
