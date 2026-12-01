package com.vericode.vericode_backend.repository;

import com.vericode.vericode_backend.model.Assessment;
import com.vericode.vericode_backend.model.AssessmentAttempt;
import com.vericode.vericode_backend.model.Role;
import com.vericode.vericode_backend.model.UserAccount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class AssessmentAttemptRepositoryTest {

    private static final Instant STARTED_AT = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired
    private AssessmentAttemptRepository attemptRepository;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    private Assessment firstAssessment;
    private Assessment secondAssessment;
    private UserAccount firstStudent;
    private UserAccount secondStudent;

    @BeforeEach
    void setUp() {
        UserAccount recruiter = saveUser("recruiter@example.com", Role.RECRUITER);
        firstStudent = saveUser("first.student@example.com", Role.STUDENT);
        secondStudent = saveUser("second.student@example.com", Role.STUDENT);

        firstAssessment = saveAssessment("Java fundamentals", recruiter);
        secondAssessment = saveAssessment("Spring Boot fundamentals", recruiter);
    }

    @Test
    void findByAssessmentAndStudentReturnsOnlyTheExactPair() {
        AssessmentAttempt expected = attemptRepository.saveAndFlush(
                newAttempt(firstAssessment, firstStudent));
        attemptRepository.saveAndFlush(newAttempt(firstAssessment, secondStudent));
        attemptRepository.saveAndFlush(newAttempt(secondAssessment, firstStudent));

        Optional<AssessmentAttempt> result = attemptRepository
                .findByAssessment_IdAndStudent_Id(firstAssessment.getId(), firstStudent.getId());

        assertTrue(result.isPresent());
        assertEquals(expected.getId(), result.orElseThrow().getId());
        assertTrue(attemptRepository
                .findByAssessment_IdAndStudent_Id(secondAssessment.getId(), secondStudent.getId())
                .isEmpty());
    }

    @Test
    void uniqueConstraintRejectsDuplicateAttemptForSameAssessmentAndStudent() {
        attemptRepository.saveAndFlush(newAttempt(firstAssessment, firstStudent));

        assertThrows(DataIntegrityViolationException.class,
                () -> attemptRepository.saveAndFlush(newAttempt(firstAssessment, firstStudent)));
    }

    @Test
    void uniqueConstraintAllowsDifferentStudentsOrDifferentAssessments() {
        attemptRepository.saveAndFlush(newAttempt(firstAssessment, firstStudent));
        attemptRepository.saveAndFlush(newAttempt(firstAssessment, secondStudent));
        attemptRepository.saveAndFlush(newAttempt(secondAssessment, firstStudent));

        assertEquals(3, attemptRepository.count());
    }

    private UserAccount saveUser(String email, Role role) {
        UserAccount user = new UserAccount();
        user.setName(email);
        user.setEmail(email);
        user.setPassword("test-password");
        user.setRole(role);
        return userAccountRepository.saveAndFlush(user);
    }

    private Assessment saveAssessment(String title, UserAccount recruiter) {
        Assessment assessment = new Assessment();
        assessment.setTitle(title);
        assessment.setDurationMinutes(30);
        assessment.setRecruiter(recruiter);
        return assessmentRepository.saveAndFlush(assessment);
    }

    private AssessmentAttempt newAttempt(Assessment assessment, UserAccount student) {
        AssessmentAttempt attempt = new AssessmentAttempt();
        attempt.setAssessment(assessment);
        attempt.setStudent(student);
        attempt.setConsentAt(STARTED_AT);
        attempt.setStartedAt(STARTED_AT);
        attempt.setDeadlineAt(STARTED_AT.plusSeconds(30 * 60L));
        return attempt;
    }
}
