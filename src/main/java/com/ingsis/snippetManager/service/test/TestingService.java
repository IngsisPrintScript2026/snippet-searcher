package com.ingsis.snippetManager.service.test;

import static com.ingsis.snippetManager.service.test.TestCaseData.envsOf;
import static com.ingsis.snippetManager.service.test.TestCaseData.fill;
import static com.ingsis.snippetManager.service.test.TestCaseData.inputsOf;
import static com.ingsis.snippetManager.service.test.TestCaseData.outputsOf;

import com.ingsis.snippetManager.dto.test.GetTestDTO;
import com.ingsis.snippetManager.dto.test.TestDTO;
import com.ingsis.snippetManager.dto.test.UpdateDTO;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.model.test.TestStatus;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.repository.test.TestSnippetsRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class TestingService {

    private final TestSnippetsRepository testSnippetsRepository;
    private final SnippetRepository snippetRepository;
    private final SnippetAccess access;

    public TestingService(
            SnippetRepository snippetRepository,
            TestSnippetsRepository testSnippetsRepository,
            SnippetAccess access) {
        this.snippetRepository = snippetRepository;
        this.testSnippetsRepository = testSnippetsRepository;
        this.access = access;
    }

    @Transactional
    protected TestSnippets createTestSnippets(TestDTO testDTO) {
        TestSnippets testSnippets =
                new TestSnippets(UUID.randomUUID(), testDTO.name(), testDTO.snippetId());
        fill(testSnippets, testDTO.inputs(), testDTO.expectedOutputs(), testDTO.envs());
        return testSnippetsRepository.save(testSnippets);
    }

    @Transactional
    public TestSnippets updateTest(UpdateDTO dto) {
        TestSnippets existing =
                testSnippetsRepository
                        .findById(dto.testId())
                        .orElseThrow(() -> new EntityNotFoundException("Test not found"));
        existing.getInputs().clear();
        existing.getExpectedOutputs().clear();
        existing.getEnvs().clear();
        fill(existing, dto.inputs(), dto.outputs(), dto.envs());
        if (dto.name() != null) {
            existing.setName(dto.name());
        }
        return testSnippetsRepository.save(existing);
    }

    @Transactional
    public void deleteTest(UUID testId) {
        TestSnippets testToDelete =
                testSnippetsRepository
                        .findById(testId)
                        .orElseThrow(() -> new EntityNotFoundException("Test not found"));
        testSnippetsRepository.delete(testToDelete);
    }

    @Transactional
    public String deleteTestsBySnippet(UUID snippetId) {
        Snippet snippet =
                snippetRepository
                        .findByIdWithTestStatus(snippetId)
                        .orElseThrow(() -> new EntityNotFoundException("Snippet not found"));
        snippet.getTestStatusList().clear();
        testSnippetsRepository.deleteAll(testSnippetsRepository.findAllBySnippetId(snippetId));
        return "Successful";
    }

    public List<GetTestDTO> getTestsBySnippetId(UUID snippetId) {
        Map<UUID, SnippetStatus> lastResults =
                snippetRepository
                        .findByIdWithTestStatus(snippetId)
                        .map(TestingService::lastResults)
                        .orElse(Map.of());
        return testSnippetsRepository.findAllBySnippetId(snippetId).stream()
                .map(test -> convertToGetDTO(test, lastResults.get(test.getId())))
                .toList();
    }

    private static Map<UUID, SnippetStatus> lastResults(Snippet snippet) {
        return snippet.getTestStatusList().stream()
                .collect(
                        Collectors.toMap(
                                TestStatus::getTestId, TestStatus::getTestStatus, (a, b) -> b));
    }

    public GetTestDTO convertToGetDTO(TestSnippets updated) {
        return convertToGetDTO(updated, null);
    }

    private GetTestDTO convertToGetDTO(TestSnippets updated, SnippetStatus status) {
        return new GetTestDTO(
                updated.getId(),
                updated.getSnippetId(),
                updated.getName(),
                inputsOf(updated),
                outputsOf(updated),
                envsOf(updated),
                status);
    }

    public TestSnippets getTest(UUID testId) {
        return testSnippetsRepository
                .findById(testId)
                .orElseThrow(() -> new RuntimeException("Test not found"));
    }

    @Transactional
    public TestSnippets createTestSnippets(TestDTO testDTO, Jwt jwt) {
        if (!access.isOwner(jwt, testDTO.snippetId())) {
            throw new RuntimeException("Snippet validation failed");
        }
        return createTestSnippets(testDTO);
    }

    @Transactional
    public TestSnippets updateTest(UpdateDTO dto, Jwt jwt) {
        if (!access.isOwner(jwt, dto.snippetId())) {
            throw new SecurityException("Snippet validation failed");
        }
        return updateTest(dto);
    }

    public List<GetTestDTO> getTestsBySnippetIds(UUID snippetId, Jwt jwt) {
        if (!access.canRead(jwt, snippetId)) {
            throw new RuntimeException("Snippet validation failed");
        }
        return getTestsBySnippetId(snippetId);
    }

    @Transactional
    public void deleteTestsBySnippet(UUID snippetId, Jwt jwt) {
        if (!access.isOwner(jwt, snippetId)) {
            throw new RuntimeException("Snippet validation failed");
        }
        deleteTestsBySnippet(snippetId);
    }
}
