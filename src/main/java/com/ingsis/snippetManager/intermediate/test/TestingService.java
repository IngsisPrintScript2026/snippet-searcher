package com.ingsis.snippetManager.intermediate.test;

import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.intermediate.engine.dto.request.TestRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.response.TestResponseDTO;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.test.model.TestCaseEnvs;
import com.ingsis.snippetManager.intermediate.test.model.TestCaseExpectedOutput;
import com.ingsis.snippetManager.intermediate.test.model.TestCasesInput;
import com.ingsis.snippetManager.intermediate.test.model.TestSnippets;
import com.ingsis.snippetManager.intermediate.test.model.dto.TestRunStartDTO;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseEnvsRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseExpectedOutputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCasesInputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestRepo;
import com.ingsis.snippetManager.redis.dto.request.TestRequestEvent;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.redis.requestProducer.TestRequestProducer;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import com.ingsis.snippetManager.snippet.TestStatus;
import com.ingsis.snippetManager.snippet.dto.testing.GetTestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestToRunDTO;
import com.ingsis.snippetManager.snippet.dto.testing.UpdateDTO;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class TestingService {

    private final AssetService assetService;
    private final TestRepo testRepo;
    private final SnippetRepo snippetRepo;
    private final UserPermissionService userPermissionService;
    private final TestRequestProducer testRequestProducer;
    private final EngineService engineService;
    private final TestCasesInputRepository inputRepository;
    private final TestCaseExpectedOutputRepository outputRepository;
    private final TestCaseEnvsRepository envsRepository;

    private static final Logger logger = LoggerFactory.getLogger(TestingService.class);

    public TestingService(
            SnippetRepo snippetRepo,
            AssetService assetService,
            TestRepo testRepo,
            UserPermissionService userPermissionService,
            TestRequestProducer testRequestProducer,
            EngineService engineService,
            TestCaseExpectedOutputRepository outputRepository,
            TestCasesInputRepository inputRepository,
            TestCaseEnvsRepository envsRepository) {
        this.snippetRepo = snippetRepo;
        this.assetService = assetService;
        this.testRepo = testRepo;
        this.userPermissionService = userPermissionService;
        this.testRequestProducer = testRequestProducer;
        this.engineService = engineService;
        this.inputRepository = inputRepository;
        this.outputRepository = outputRepository;
        this.envsRepository = envsRepository;
    }

    private String getToken(Jwt token) {
        return token.getTokenValue();
    }

    private static String getOwnerId(Jwt jwt) {
        return jwt.getClaimAsString("sub");
    }

    private boolean validateSnippet(
            String subject,
            UUID snippetId,
            AuthorizationActions authorizationActions,
            String token) {
        return userPermissionService
                .getUserSnippets(subject, authorizationActions, token)
                .contains(snippetId);
    }

    @Transactional
    protected TestSnippets createTestSnippets(TestDTO testDTO) {
        TestSnippets testSnippets =
                new TestSnippets(UUID.randomUUID(), testDTO.name(), testDTO.snippetId());
        fill(testSnippets, testDTO.inputs(), testDTO.expectedOutputs(), testDTO.envs());
        return testRepo.save(testSnippets);
    }

    @Transactional
    public TestSnippets updateTest(UpdateDTO dto) {
        TestSnippets existing =
                testRepo.findById(dto.testId())
                        .orElseThrow(() -> new EntityNotFoundException("Test not found"));
        existing.getInputs().clear();
        existing.getExpectedOutputs().clear();
        existing.getEnvs().clear();
        fill(existing, dto.inputs(), dto.outputs(), dto.envs());
        if (dto.name() != null) {
            existing.setName(dto.name());
        }
        return testRepo.save(existing);
    }

    /** Inputs and outputs keep their order (US #8); a repeated env key keeps its first value. */
    private static void fill(
            TestSnippets test,
            List<String> inputs,
            List<String> outputs,
            Map<String, String> envs) {
        for (String input : inputs) {
            test.getInputs().add(new TestCasesInput(UUID.randomUUID(), input, test));
        }
        for (String output : outputs) {
            test.getExpectedOutputs()
                    .add(new TestCaseExpectedOutput(UUID.randomUUID(), output, test));
        }
        Map<String, String> uniqueEnvs = new LinkedHashMap<>();
        envs.forEach(uniqueEnvs::putIfAbsent);
        uniqueEnvs.forEach(
                (key, value) ->
                        test.getEnvs().add(new TestCaseEnvs(UUID.randomUUID(), key, value, test)));
    }

    private static List<String> inputsOf(TestSnippets test) {
        return test.getInputs().stream().map(TestCasesInput::getInputUrl).toList();
    }

    private static List<String> outputsOf(TestSnippets test) {
        return test.getExpectedOutputs().stream().map(TestCaseExpectedOutput::getOutput).toList();
    }

    private static Map<String, String> envsOf(TestSnippets test) {
        return test.getEnvs() == null
                ? Map.of()
                : test.getEnvs().stream()
                        .collect(Collectors.toMap(TestCaseEnvs::getKey, TestCaseEnvs::getValue));
    }

    @Transactional
    public void deleteTest(UUID testId) {
        TestSnippets testToDelete =
                testRepo.findById(testId)
                        .orElseThrow(() -> new EntityNotFoundException("Test not found"));
        testRepo.delete(testToDelete);
    }

    @Transactional
    public String deleteTestsBySnippet(UUID snippetId) {
        Snippet snippet =
                snippetRepo
                        .findByIdWithTestStatus(snippetId)
                        .orElseThrow(() -> new EntityNotFoundException("Snippet not found"));

        snippet.getTestStatusList().clear();
        testRepo.deleteAll(testRepo.findAllBySnippetId(snippetId));
        return "Successful";
    }

    /** Each test comes with the result of its last automatic run (US #16). */
    public List<GetTestDTO> getTestsBySnippetId(UUID snippetId) {
        List<TestSnippets> tests = testRepo.findAllBySnippetId(snippetId);
        Map<UUID, SnippetStatus> lastResults =
                snippetRepo
                        .findByIdWithTestStatus(snippetId)
                        .map(
                                snippet ->
                                        snippet.getTestStatusList().stream()
                                                .collect(
                                                        Collectors.toMap(
                                                                TestStatus::getTestId,
                                                                TestStatus::getTestStatus,
                                                                (a, b) -> b)))
                        .orElse(Map.of());
        return tests.stream()
                .map(test -> convertToGetDTO(test, lastResults.get(test.getId())))
                .toList();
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

    @Transactional
    public TestResponseDTO runTestCase(TestToRunDTO testToRunDTO, Jwt jwt) {
        TestSnippets testCase = readableTest(testToRunDTO, jwt);
        Snippet snippet = snippetOf(testToRunDTO);
        ResponseEntity<TestResponseDTO> engineResponse =
                engineService.test(testRequest(testCase, snippet), getToken(jwt));
        if (!engineResponse.getStatusCode().is2xxSuccessful()) {
            throw new RuntimeException("Engine failed: " + engineResponse.getStatusCode());
        }
        return engineResponse.getBody();
    }

    /**
     * US #9: starts the test as an interactive session fed with the test's inputs, so the UI shows
     * each output as soon as it comes out (polling /snippet/interactive/{id}/events) and marks it
     * against the expected one; the final result is computed when the session finishes.
     */
    public TestRunStartDTO startTestRun(TestToRunDTO testToRunDTO, Jwt jwt) {
        TestSnippets testCase = readableTest(testToRunDTO, jwt);
        Snippet snippet = snippetOf(testToRunDTO);
        StartInteractiveRequest request =
                new StartInteractiveRequest(
                        testCase.getSnippetId(),
                        SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()),
                        snippet.getVersion(),
                        envsOf(testCase),
                        inputsOf(testCase));
        ResponseEntity<StartInteractiveResponse> started =
                engineService.startInteractive(request, getToken(jwt));
        if (!started.getStatusCode().is2xxSuccessful() || started.getBody() == null) {
            throw new RuntimeException("Engine failed: " + started.getStatusCode());
        }
        return new TestRunStartDTO(started.getBody().sessionId(), outputsOf(testCase));
    }

    private TestSnippets readableTest(TestToRunDTO testToRunDTO, Jwt jwt) {
        if (!canRead(testToRunDTO.snippetId(), jwt)) {
            throw new RuntimeException("Snippet validation failed");
        }
        TestSnippets testCase =
                testRepo.findById(testToRunDTO.testCaseId())
                        .orElseThrow(() -> new RuntimeException("TestCase not found"));
        requireContent(testCase.getSnippetId());
        return testCase;
    }

    private Snippet snippetOf(TestToRunDTO testToRunDTO) {
        return snippetRepo
                .findById(testToRunDTO.snippetId())
                .orElseThrow(() -> new RuntimeException("Snippet not found"));
    }

    private void requireContent(UUID snippetId) {
        String content = assetService.getSnippet(snippetId).getBody();
        if (content == null || content.isBlank()) {
            throw new RuntimeException("Snippet content is empty");
        }
    }

    private static TestRequestDTO testRequest(TestSnippets test, Snippet snippet) {
        return new TestRequestDTO(
                test.getSnippetId(),
                inputsOf(test),
                outputsOf(test),
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()),
                snippet.getVersion(),
                envsOf(test));
    }

    /** Owners and users it was shared with can read the snippet and its tests (US #7). */
    private boolean canRead(UUID snippetId, Jwt jwt) {
        return validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))
                || validateSnippet(
                        getOwnerId(jwt), snippetId, AuthorizationActions.READ, getToken(jwt));
    }

    public TestSnippets getTest(UUID testId) {
        return testRepo.findById(testId).orElseThrow(() -> new RuntimeException("Test not found"));
    }

    @Transactional
    public TestSnippets createTestSnippets(TestDTO testDTO, Jwt jwt) {
        if (!validateSnippet(
                getOwnerId(jwt), testDTO.snippetId(), AuthorizationActions.ALL, getToken(jwt))) {
            throw new RuntimeException("Snippet validation failed");
        }
        return createTestSnippets(testDTO);
    }

    @Transactional
    public TestSnippets updateTest(UpdateDTO dto, Jwt jwt) {
        if (!validateSnippet(
                getOwnerId(jwt), dto.snippetId(), AuthorizationActions.ALL, getToken(jwt))) {
            throw new SecurityException("Snippet validation failed");
        }
        return updateTest(dto);
    }

    public List<GetTestDTO> getTestsBySnippetIds(UUID snippetId, Jwt jwt) {
        if (!canRead(snippetId, jwt)) {
            throw new RuntimeException("Snippet validation failed");
        }
        return getTestsBySnippetId(snippetId);
    }

    @Transactional
    public void deleteTestsBySnippet(UUID snippetId, Jwt jwt) {
        if (!validateSnippet(getOwnerId(jwt), snippetId, AuthorizationActions.ALL, getToken(jwt))) {
            throw new RuntimeException("Snippet validation failed");
        }
        deleteTestsBySnippet(snippetId);
    }

    @Transactional
    public void runAllTestsForSnippet(UUID snippetId, Jwt jwt) {
        runAllTestsForSnippet(snippetId, getOwnerId(jwt));
    }

    /**
     * US #16: every test of the snippet is sent to the engine and stays PENDING until its result
     * comes back (TestResultConsumer).
     */
    @Transactional
    public void runAllTestsForSnippet(UUID snippetId, String ownerId) {
        List<TestSnippets> testCases = testRepo.findAllBySnippetId(snippetId);
        Snippet snippet =
                snippetRepo
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Snippet not found"));
        if (testCases.isEmpty()) {
            return;
        }
        for (TestSnippets test : testCases) {
            snippet.addOrUpdateTestStatus(test.getId(), SnippetStatus.PENDING);
            logger.info(
                    "Publishing test execution request for testId {} and snippetId {}",
                    test.getId(),
                    snippetId);
            testRequestProducer.publish(testEvent(ownerId, test, snippet));
        }
        snippetRepo.save(snippet);
    }

    private static TestRequestEvent testEvent(String ownerId, TestSnippets test, Snippet snippet) {
        return new TestRequestEvent(
                ownerId,
                test.getId(),
                snippet.getId(),
                SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()),
                snippet.getVersion(),
                inputsOf(test),
                outputsOf(test),
                envsOf(test));
    }
}
