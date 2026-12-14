package com.ingsis.snippetManager.service.test;

import static com.ingsis.snippetManager.service.test.TestCaseData.envsOf;
import static com.ingsis.snippetManager.service.test.TestCaseData.inputsOf;
import static com.ingsis.snippetManager.service.test.TestCaseData.outputsOf;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.dto.engine.request.TestRequestDTO;
import com.ingsis.snippetManager.dto.engine.response.TestResponseDTO;
import com.ingsis.snippetManager.dto.event.request.TestRequestEvent;
import com.ingsis.snippetManager.dto.test.TestRunStartDTO;
import com.ingsis.snippetManager.dto.test.TestToRunDTO;
import com.ingsis.snippetManager.messaging.producer.TestRequestProducer;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.repository.test.TestSnippetsRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class TestRunService {

    private static final Logger logger = LoggerFactory.getLogger(TestRunService.class);
    private final AssetClient assetClient;
    private final TestSnippetsRepository testSnippetsRepository;
    private final SnippetRepository snippetRepository;
    private final SnippetAccess access;
    private final TestRequestProducer testRequestProducer;
    private final EngineClient engineClient;

    public TestRunService(
            SnippetRepository snippetRepository,
            AssetClient assetClient,
            TestSnippetsRepository testSnippetsRepository,
            SnippetAccess access,
            TestRequestProducer testRequestProducer,
            EngineClient engineClient) {
        this.snippetRepository = snippetRepository;
        this.assetClient = assetClient;
        this.testSnippetsRepository = testSnippetsRepository;
        this.access = access;
        this.testRequestProducer = testRequestProducer;
        this.engineClient = engineClient;
    }

    @Transactional
    public TestResponseDTO runTestCase(TestToRunDTO testToRunDTO, Jwt jwt) {
        TestSnippets testCase = readableTest(testToRunDTO, jwt);
        Snippet snippet = snippetOf(testToRunDTO.snippetId());
        ResponseEntity<TestResponseDTO> engineResponse =
                engineClient.test(testRequest(testCase, snippet), jwt.getTokenValue());
        if (!engineResponse.getStatusCode().is2xxSuccessful()) {
            throw new RuntimeException("Engine failed: " + engineResponse.getStatusCode());
        }
        return engineResponse.getBody();
    }

    public TestRunStartDTO startTestRun(TestToRunDTO testToRunDTO, Jwt jwt) {
        TestSnippets testCase = readableTest(testToRunDTO, jwt);
        Snippet snippet = snippetOf(testToRunDTO.snippetId());
        StartInteractiveRequest request =
                new StartInteractiveRequest(
                        testCase.getSnippetId(),
                        languageOf(snippet),
                        snippet.getVersion(),
                        envsOf(testCase),
                        inputsOf(testCase));
        ResponseEntity<StartInteractiveResponse> started =
                engineClient.startInteractive(request, jwt.getTokenValue());
        if (!started.getStatusCode().is2xxSuccessful() || started.getBody() == null) {
            throw new RuntimeException("Engine failed: " + started.getStatusCode());
        }
        return new TestRunStartDTO(started.getBody().sessionId(), outputsOf(testCase));
    }

    private TestSnippets readableTest(TestToRunDTO testToRunDTO, Jwt jwt) {
        if (!access.canRead(jwt, testToRunDTO.snippetId())) {
            throw new RuntimeException("Snippet validation failed");
        }
        TestSnippets testCase =
                testSnippetsRepository
                        .findById(testToRunDTO.testCaseId())
                        .orElseThrow(() -> new RuntimeException("TestCase not found"));
        requireContent(testCase.getSnippetId());
        return testCase;
    }

    private Snippet snippetOf(UUID snippetId) {
        return snippetRepository
                .findById(snippetId)
                .orElseThrow(() -> new RuntimeException("Snippet not found"));
    }

    private void requireContent(UUID snippetId) {
        String content = assetClient.getSnippet(snippetId).getBody();
        if (content == null || content.isBlank()) {
            throw new RuntimeException("Snippet content is empty");
        }
    }

    private static SupportedLanguage languageOf(Snippet snippet) {
        return SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase());
    }

    private static TestRequestDTO testRequest(TestSnippets test, Snippet snippet) {
        return new TestRequestDTO(
                test.getSnippetId(),
                inputsOf(test),
                outputsOf(test),
                languageOf(snippet),
                snippet.getVersion(),
                envsOf(test));
    }

    @Transactional
    public void runAllTestsForSnippet(UUID snippetId, Jwt jwt) {
        runAllTestsForSnippet(snippetId, SnippetAccess.ownerId(jwt));
    }

    @Transactional
    public void runAllTestsForSnippet(UUID snippetId, String ownerId) {
        List<TestSnippets> testCases = testSnippetsRepository.findAllBySnippetId(snippetId);
        Snippet snippet = snippetOf(snippetId);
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
        snippetRepository.save(snippet);
    }

    private static TestRequestEvent testEvent(String ownerId, TestSnippets test, Snippet snippet) {
        return new TestRequestEvent(
                ownerId,
                test.getId(),
                snippet.getId(),
                languageOf(snippet),
                snippet.getVersion(),
                inputsOf(test),
                outputsOf(test),
                envsOf(test));
    }
}
