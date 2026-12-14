package com.ingsis.snippetManager.service.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.event.request.TestRequestEvent;
import com.ingsis.snippetManager.dto.test.GetTestDTO;
import com.ingsis.snippetManager.dto.test.UpdateDTO;
import com.ingsis.snippetManager.messaging.producer.TestRequestProducer;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.test.TestCaseEnvs;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.repository.test.TestSnippetsRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TestingServiceTest {

    private final SnippetRepository snippetRepository = mock(SnippetRepository.class);
    private final TestSnippetsRepository testSnippetsRepository =
            mock(TestSnippetsRepository.class);
    private final TestRequestProducer producer = mock(TestRequestProducer.class);

    private final SnippetAccess access = new SnippetAccess(mock(PermissionClient.class));
    private final TestingService service =
            new TestingService(snippetRepository, testSnippetsRepository, access);
    private final TestRunService runs =
            new TestRunService(
                    snippetRepository,
                    mock(AssetClient.class),
                    testSnippetsRepository,
                    access,
                    producer,
                    mock(EngineClient.class));

    private final UUID snippetId = UUID.randomUUID();
    private final Snippet snippet = new Snippet(snippetId, "s", "", "printscript", "1.0");

    private TestSnippets test(String name) {
        return new TestSnippets(UUID.randomUUID(), name, snippetId);
    }

    @Test
    void updateReplacesTheEnvsInsteadOfAddingToThem() {
        TestSnippets existing = test("t");
        existing.getEnvs().add(new TestCaseEnvs(UUID.randomUUID(), "OLD", "1", existing));
        when(testSnippetsRepository.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(testSnippetsRepository.save(existing)).thenReturn(existing);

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
        when(snippetRepository.findByIdWithTestStatus(snippetId)).thenReturn(Optional.of(snippet));
        when(testSnippetsRepository.findAllBySnippetId(snippetId)).thenReturn(tests);

        service.deleteTestsBySnippet(snippetId);

        verify(testSnippetsRepository).deleteAll(tests);
        verify(testSnippetsRepository, never()).deleteById(any());
        assertEquals(0, snippet.getTestStatusList().size());
    }

    @Test
    void testsAreListedWithTheResultOfTheirLastAutomaticRun() {
        TestSnippets ran = test("ran");
        TestSnippets neverRan = test("never ran");
        snippet.addOrUpdateTestStatus(ran.getId(), SnippetStatus.FAILED);
        when(testSnippetsRepository.findAllBySnippetId(snippetId))
                .thenReturn(List.of(ran, neverRan));
        when(snippetRepository.findByIdWithTestStatus(snippetId)).thenReturn(Optional.of(snippet));

        List<GetTestDTO> listed = service.getTestsBySnippetId(snippetId);

        assertEquals(SnippetStatus.FAILED, listed.get(0).status());
        assertNull(listed.get(1).status());
    }

    @Test
    void runningAllTestsPublishesEachOneAndLeavesItPending() {
        List<TestSnippets> tests = List.of(test("a"), test("b"));
        when(testSnippetsRepository.findAllBySnippetId(snippetId)).thenReturn(tests);
        when(snippetRepository.findById(snippetId)).thenReturn(Optional.of(snippet));

        runs.runAllTestsForSnippet(snippetId, "ana");

        ArgumentCaptor<TestRequestEvent> published =
                ArgumentCaptor.forClass(TestRequestEvent.class);
        verify(producer, times(2)).publish(published.capture());
        assertEquals(tests.get(0).getId(), published.getAllValues().get(0).testId());
        assertEquals(2, snippet.getTestStatusList().size());
        snippet.getTestStatusList()
                .forEach(status -> assertEquals(SnippetStatus.PENDING, status.getTestStatus()));
        verify(snippetRepository).save(snippet);
    }
}
