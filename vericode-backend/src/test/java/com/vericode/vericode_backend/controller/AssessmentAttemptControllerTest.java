package com.vericode.vericode_backend.controller;

import com.vericode.vericode_backend.Service.AssessmentAttemptService;
import com.vericode.vericode_backend.dto.AssessmentAttemptResponseDTO;
import com.vericode.vericode_backend.repository.AssessmentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssessmentAttemptController.class)
@AutoConfigureMockMvc(addFilters = false)
class AssessmentAttemptControllerTest {

    private static final int ASSESSMENT_ID = 12;
    private static final int STUDENT_ID = 42;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AssessmentAttemptService attemptService;

    @MockitoBean
    private AssessmentRepository assessmentRepository;

    @Test
    void unauthenticatedRequestsAreRejectedBeforeCheckingAssignment() throws Exception {
        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/Assessments/{assessmentId}/start", ASSESSMENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentConfirmed\":true}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(attemptService, assessmentRepository);
    }

    @Test
    void recruiterCannotReadOrStartAStudentAttempt() throws Exception {
        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID)
                        .sessionAttr("userId", 7)
                        .sessionAttr("role", "RECRUITER"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/Assessments/{assessmentId}/start", ASSESSMENT_ID)
                        .sessionAttr("userId", 7)
                        .sessionAttr("role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentConfirmed\":true}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(attemptService, assessmentRepository);
    }

    @Test
    void studentSessionWithNonIntegerUserIdIsForbidden() throws Exception {
        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID)
                        .sessionAttr("userId", "42")
                        .sessionAttr("role", "STUDENT"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(attemptService, assessmentRepository);
    }

    @Test
    void unassignedStudentCannotReadOrStartAnAttempt() throws Exception {
        when(assessmentRepository.isStudentAssignedToAssessment(ASSESSMENT_ID, STUDENT_ID))
                .thenReturn(false);

        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID)
                        .sessionAttr("userId", STUDENT_ID)
                        .sessionAttr("role", "STUDENT"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/Assessments/{assessmentId}/start", ASSESSMENT_ID)
                        .sessionAttr("userId", STUDENT_ID)
                        .sessionAttr("role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentConfirmed\":true}"))
                .andExpect(status().isForbidden());

        verify(assessmentRepository, org.mockito.Mockito.times(2))
                .isStudentAssignedToAssessment(ASSESSMENT_ID, STUDENT_ID);
        verifyNoInteractions(attemptService);
    }

    @Test
    void assignedStudentCanReadTheirExistingAttempt() throws Exception {
        when(assessmentRepository.isStudentAssignedToAssessment(ASSESSMENT_ID, STUDENT_ID))
                .thenReturn(true);
        when(attemptService.get(ASSESSMENT_ID, STUDENT_ID))
                .thenReturn(Optional.of(response()));

        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID)
                        .sessionAttr("userId", STUDENT_ID)
                        .sessionAttr("role", "STUDENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(9))
                .andExpect(jsonPath("$.remainingSeconds").value(120))
                .andExpect(jsonPath("$.submissionAllowed").value(true));

        verify(attemptService).get(ASSESSMENT_ID, STUDENT_ID);
    }

    @Test
    void assignedStudentReceivesNoContentWhenNoAttemptExists() throws Exception {
        when(assessmentRepository.isStudentAssignedToAssessment(ASSESSMENT_ID, STUDENT_ID))
                .thenReturn(true);
        when(attemptService.get(ASSESSMENT_ID, STUDENT_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/Assessments/{assessmentId}/attempt", ASSESSMENT_ID)
                        .sessionAttr("userId", STUDENT_ID)
                        .sessionAttr("role", "STUDENT"))
                .andExpect(status().isNoContent());

        verify(attemptService).get(ASSESSMENT_ID, STUDENT_ID);
    }

    @Test
    void assignedStudentCanStartAttemptAfterConfirmingConsent() throws Exception {
        when(assessmentRepository.isStudentAssignedToAssessment(ASSESSMENT_ID, STUDENT_ID))
                .thenReturn(true);
        when(attemptService.start(ASSESSMENT_ID, STUDENT_ID, true)).thenReturn(response());

        mockMvc.perform(post("/Assessments/{assessmentId}/start", ASSESSMENT_ID)
                        .sessionAttr("userId", STUDENT_ID)
                        .sessionAttr("role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentConfirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(9))
                .andExpect(jsonPath("$.submissionAllowed").value(true));

        verify(attemptService).start(ASSESSMENT_ID, STUDENT_ID, true);
    }

    private AssessmentAttemptResponseDTO response() {
        Instant startedAt = Instant.parse("2026-11-30T10:00:00Z");
        return new AssessmentAttemptResponseDTO(
                9,
                startedAt,
                startedAt,
                startedAt.plusSeconds(1800),
                null,
                120,
                130,
                true
        );
    }
}
