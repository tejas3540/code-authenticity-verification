package com.vericode.vericode_backend.Service;

import com.vericode.vericode_backend.dto.TestCaseRequestDTO;
import com.vericode.vericode_backend.dto.TestCaseResponseDTO;
import com.vericode.vericode_backend.model.Question;
import com.vericode.vericode_backend.model.TestCase;
import com.vericode.vericode_backend.repository.QuestionRepository;
import com.vericode.vericode_backend.repository.TestCaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TestCaseServiceTest {
    @Mock private TestCaseRepository testCaseRepository;
    @Mock private QuestionRepository questionRepository;
    private TestCaseService service;

    @BeforeEach
    void setUp() {
        service = new TestCaseService(testCaseRepository, questionRepository);
    }

    @Test
    void studentViewRedactsInputAndExpectedOutputForHiddenCases() {
        TestCase hidden = testCase(7, true, "secret input", "secret output", 5);
        when(testCaseRepository.findByQuestion_IdOrderByIdAsc(7)).thenReturn(List.of(hidden));

        List<TestCaseResponseDTO> result = service.findForQuestion(7, true);

        assertEquals(1, result.size());
        assertEquals(7, result.get(0).getQuestionId());
        assertTrue(result.get(0).isHidden());
        assertEquals("", result.get(0).getInput());
        assertEquals("", result.get(0).getExpectedOutput());
        assertEquals(5, result.get(0).getPoints());
    }

    @Test
    void studentViewKeepsInputAndExpectedOutputForVisibleCases() {
        TestCase visible = testCase(7, false, "2 3", "5", 2);
        when(testCaseRepository.findByQuestion_IdOrderByIdAsc(7)).thenReturn(List.of(visible));

        List<TestCaseResponseDTO> result = service.findForQuestion(7, true);

        assertEquals("2 3", result.get(0).getInput());
        assertEquals("5", result.get(0).getExpectedOutput());
        assertFalse(result.get(0).isHidden());
    }

    @Test
    void nonStudentViewCanReadHiddenCaseDetails() {
        TestCase hidden = testCase(7, true, "private input", "private output", 10);
        when(testCaseRepository.findByQuestion_IdOrderByIdAsc(7)).thenReturn(List.of(hidden));

        List<TestCaseResponseDTO> result = service.findForQuestion(7, false);

        assertTrue(result.get(0).isHidden());
        assertEquals("private input", result.get(0).getInput());
        assertEquals("private output", result.get(0).getExpectedOutput());
    }

    @Test
    void createMapsRequestAndQuestionToPersistedTestCase() {
        Question question = new Question();
        question.setId(7);
        TestCaseRequestDTO request = new TestCaseRequestDTO();
        request.setQuestionId(7);
        request.setInput("1 4");
        request.setExpectedOutput("5");
        request.setHidden(true);
        request.setPoints(3);
        when(questionRepository.findById(7)).thenReturn(Optional.of(question));
        when(testCaseRepository.save(any(TestCase.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TestCaseResponseDTO response = service.create(request);

        ArgumentCaptor<TestCase> captor = ArgumentCaptor.forClass(TestCase.class);
        verify(testCaseRepository).save(captor.capture());
        TestCase saved = captor.getValue();
        assertSame(question, saved.getQuestion());
        assertEquals("1 4", saved.getInput());
        assertEquals("5", saved.getExpectedOutput());
        assertTrue(saved.isHidden());
        assertEquals(3, saved.getPoints());
        assertEquals(7, response.getQuestionId());
    }

    @Test
    void createDoesNotPersistWhenQuestionDoesNotExist() {
        TestCaseRequestDTO request = new TestCaseRequestDTO();
        request.setQuestionId(404);
        request.setInput("1");
        request.setExpectedOutput("1");
        when(questionRepository.findById(404)).thenReturn(Optional.empty());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class, () -> service.create(request));

        assertEquals("Question not found", exception.getMessage());
        verify(testCaseRepository, never()).save(any(TestCase.class));
    }

    @Test
    void deleteDelegatesToRepository() {
        service.delete(19);
        verify(testCaseRepository).deleteById(19);
    }

    private TestCase testCase(Integer questionId, boolean hidden,
                              String input, String expectedOutput, Integer points) {
        Question question = new Question();
        question.setId(questionId);
        TestCase testCase = new TestCase();
        testCase.setQuestion(question);
        testCase.setHidden(hidden);
        testCase.setInput(input);
        testCase.setExpectedOutput(expectedOutput);
        testCase.setPoints(points);
        return testCase;
    }
}
