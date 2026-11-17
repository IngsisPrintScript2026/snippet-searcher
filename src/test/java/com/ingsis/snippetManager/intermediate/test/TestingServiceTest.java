package com.ingsis.snippetManager.intermediate.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.test.model.TestCaseEnvs;
import com.ingsis.snippetManager.intermediate.test.model.TestSnippets;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseEnvsRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseExpectedOutputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCasesInputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestRepo;
import com.ingsis.snippetManager.redis.dto.request.TestRequestEvent;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.redis.requestProducer.TestRequestProducer;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import com.ingsis.snippetManager.snippet.dto.testing.GetTestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.UpdateDTO;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** US #8 (tests of a snippet) and US #16 (automatic runs and their results). */
class TestingServiceTest {

    private final SnippetRepo snippetRepo = mock(SnippetRepo.class);
    private final TestRepo testRepo = mock(TestRepo.class);
    private final TestRequestProducer producer = mock(TestRequestProducer.class);

    private final TestingService service =
            new TestingService(
                    snippetRepo,
                    mock(AssetService.class),
                    testRepo,
                    mock(UserPermissionService.class),
                    producer,
                    mock(EngineService.class),
                    mock(TestCaseExpectedOutputRepository.class),
                    mock(TestCasesInputRepository.class),
                    mock(TestCaseEnvsRepository.class));

    private final UUID snippetId = UUID.randomUUID();
    private final Snippet snippet = new Snippet(snippetId, "s", "", "printscript", "1.0");

    private TestSnippets test(String name) {
        return new TestSnippets(UUID.randomUUID(), name, snippetId);
    }

    @Test
    void updateReplacesTheEnvsInsteadOfAddingToThem() {
        TestSnippets existing = test("t");
        existing.getEnvs().add(new TestCaseEnvs(UUID.randomUUID(), "OLD", "1", existing));
        when(testRepo.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(testRepo.save(existing)).thenReturn(existing);

        service.updateTest(
                new UpdateDTO(
                        existing.getId(),
                        snippetId,
                        "t",
                        List.of(),
                        List.of(),
                        Map.of("NEW", "2")));

        assertEquals(1, existing.getEnvs().size());
        assertEquals("NEW", existing.getEnvs().get(0).getKey());
    }

    @Test
    void deleteBySnippetRemovesEveryTestOfTheSnippet() {
        List<TestSnippets> tests = List.of(test("a"), test("b"));
        snippet.addOrUpdateTestStatus(tests.get(0).getId(), SnippetStatus.PASSED);
        when(snippetRepo.findByIdWithTestStatus(snippetId)).thenReturn(Optional.of(snippet));
        when(testRepo.findAllBySnippetId(snippetId)).thenReturn(tests);

        service.deleteTestsBySnippet(snippetId);

        verify(testRepo).deleteAll(tests);
        verify(testRepo, never()).deleteById(any());
        assertEquals(0, snippet.getTestStatusList().size());
    }

    @Test
    void testsAreListedWithTheResultOfTheirLastAutomaticRun() {
        TestSnippets ran = test("ran");
        TestSnippets neverRan = test("never ran");
        snippet.addOrUpdateTestStatus(ran.getId(), SnippetStatus.FAILED);
        when(testRepo.findAllBySnippetId(snippetId)).thenReturn(List.of(ran, neverRan));
        when(snippetRepo.findByIdWithTestStatus(snippetId)).thenReturn(Optional.of(snippet));

        List<GetTestDTO> listed = service.getTestsBySnippetId(snippetId);

        assertEquals(SnippetStatus.FAILED, listed.get(0).status());
        assertNull(listed.get(1).status());
    }

    @Test
    void runningAllTestsPublishesEachOneAndLeavesItPending() {
        List<TestSnippets> tests = List.of(test("a"), test("b"));
        when(testRepo.findAllBySnippetId(snippetId)).thenReturn(tests);
        when(snippetRepo.findById(snippetId)).thenReturn(Optional.of(snippet));

        service.runAllTestsForSnippet(snippetId, "ana");

        ArgumentCaptor<TestRequestEvent> published =
                ArgumentCaptor.forClass(TestRequestEvent.class);
        verify(producer, times(2)).publish(published.capture());
        assertEquals(tests.get(0).getId(), published.getAllValues().get(0).testId());
        assertEquals(2, snippet.getTestStatusList().size());
        snippet.getTestStatusList()
                .forEach(status -> assertEquals(SnippetStatus.PENDING, status.getTestStatus()));
        verify(snippetRepo).save(snippet);
    }
}
