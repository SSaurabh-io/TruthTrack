
package com.truthtrack.investigation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.truthtrack.identity.service.UserService;
import com.truthtrack.investigation.dto.CreateInvestigationRequest;
import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.ResearchDepth;
import com.truthtrack.investigation.service.InvestigationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvestigationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserService userService;

    @Autowired
    private InvestigationService investigationService;

    @Test
    void getInvestigationsWithoutLoginReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/investigations"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "owner@example.com")
    void authenticatedUserCanCreateInvestigation() throws Exception {

        userService.registerUser(
                "Test Owner",
                "owner@example.com",
                "TestPassword123!"
        );

        CreateInvestigationRequest request = new CreateInvestigationRequest(
                "Exercise and Sleep",
                "Does regular physical exercise improve sleep quality in adults?",
                InvestigationCategory.GENERAL,
                ResearchDepth.STANDARD
        );

        mockMvc.perform(post("/api/v1/investigations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Exercise and Sleep"))
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    @WithMockUser(username = "owner@example.com")
    void userCanOnlyRetrieveTheirOwnInvestigations() throws Exception {

        var owner = userService.registerUser(
                "Test Owner",
                "owner@example.com",
                "TestPassword123!"
        );

        var anotherUser = userService.registerUser(
                "Another User",
                "another@example.com",
                "TestPassword123!"
        );

        investigationService.createInvestigation(
                owner,
                "Owner Investigation",
                "Question belonging to owner",
                InvestigationCategory.GENERAL,
                ResearchDepth.STANDARD
        );

        investigationService.createInvestigation(
                anotherUser,
                "Another User Investigation",
                "Question belonging to another user",
                InvestigationCategory.GENERAL,
                ResearchDepth.STANDARD
        );

        mockMvc.perform(get("/api/v1/investigations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Owner Investigation"));
    }
}
