package com.ingsis.snippetManager.intermediate.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.intermediate.engine.dto.response.TestResponseDTO;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.test.model.TestSnippets;
import com.ingsis.snippetManager.intermediate.test.model.dto.TestRunStartDTO;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseEnvsRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCaseExpectedOutputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestCasesInputRepository;
import com.ingsis.snippetManager.intermediate.test.repos.TestRepo;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.redis.requestProducer.TestRequestProducer;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import com.ingsis.snippetManager.snippet.dto.testing.TestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestToRunDTO;
import com.ingsis.snippetManager.snippet.dto.testing.UpdateDTO;
import jakarta.persistence.EntityNotFoundException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/** US #8, #9 and #16: tests are created, edited, run on demand and after every edit. */
class TestingServiceFlowsTest {

    private final SnippetRepo snippets = mock(SnippetRepo.class);
    private final AssetService assets = mock(AssetService.class);
    private final TestRepo tests = mock(TestRepo.class);
    private final UserPermissionService permissions = mock(UserPermissionService.class);
    private final TestRequestProducer producer = mock(TestRequestProducer.class);
    private final EngineService engine = mock(EngineService.class);
    private final TestingService service =
            new TestingService(
                    snippets,
                    assets,
                    tests,
                    permissions,
                    producer,
                    engine,
                    mock(TestCaseExpectedOutputRepository.class),
                    mock(TestCasesInputRepository.class),
                    mock(TestCaseEnvsRepository.class));
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
    private final UUID id = snippet.getId();

    @BeforeEach
    void setUp() {
        when(snippets.findById(id)).thenReturn(Optional.of(snippet));
        when(snippets.findByIdWithTestStatus(id)).thenReturn(Optional.of(snippet));
        when(permissions.getUserSnippets("ana", AuthorizationActions.ALL, "t"))
                .thenReturn(List.of(id));
        when(permissions.getUserSnippets("ana", AuthorizationActions.READ, "t"))
                .thenReturn(List.of());
        when(tests.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private TestSnippets created() {
        Map<String, String> envs = new LinkedHashMap<>();
        envs.put("NOMBRE", "Ana");
        return service.createTestSnippets(
                new TestDTO(id, "t1", List.of("Ana"), List.of("Hola Ana"), envs), jwt);
    }

    @Test
    void createsAndEditsTestsInOrder() {
        TestSnippets test = created();
        assertEquals("Ana", test.getInputs().get(0).getInputUrl());
        assertEquals("Hola Ana", test.getExpectedOutputs().get(0).getOutput());
        assertEquals("Ana", test.getEnvs().get(0).getValue());

        when(tests.findById(test.getId())).thenReturn(Optional.of(test));
        TestSnippets edited =
                service.updateTest(
                        new UpdateDTO(test.getId(), id, "t2", List.of(), List.of("Hola"), Map.of()),
                        jwt);
        assertEquals("t2", edited.getName());
        assertEquals(1, edited.getExpectedOutputs().size());

        assertThrows(
                EntityNotFoundException.class,
                () ->
                        service.updateTest(
                                new UpdateDTO(
                                        UUID.randomUUID(),
                                        id,
                                        null,
                                        List.of(),
                                        List.of(),
                                        Map.of())));
        UUID foreign = UUID.randomUUID();
        assertThrows(
                RuntimeException.class,
                () ->
                        service.createTestSnippets(
                                new TestDTO(foreign, "x", List.of(), List.of(), Map.of()), jwt));
        assertThrows(
                SecurityException.class,
                () ->
                        service.updateTest(
                                new UpdateDTO(
                                        test.getId(),
                                        foreign,
                                        null,
                                        List.of(),
                                        List.of(),
                                        Map.of()),
                                jwt));
    }

    @Test
    void listsDeletesAndFindsTests() {
        TestSnippets test = created();
        when(tests.findAllBySnippetId(id)).thenReturn(List.of(test));
        assertEquals("t1", service.getTestsBySnippetIds(id, jwt).get(0).name());
        assertThrows(
                RuntimeException.class, () -> service.getTestsBySnippetIds(UUID.randomUUID(), jwt));

        when(tests.findById(test.getId())).thenReturn(Optional.of(test));
        assertEquals(id, service.getTest(test.getId()).getSnippetId());
        service.deleteTest(test.getId());
        verify(tests).delete(test);
        assertThrows(EntityNotFoundException.class, () -> service.deleteTest(UUID.randomUUID()));
        assertThrows(RuntimeException.class, () -> service.getTest(UUID.randomUUID()));

        service.deleteTestsBySnippet(id, jwt);
        verify(tests).deleteAll(List.of(test));
        assertThrows(
                RuntimeException.class, () -> service.deleteTestsBySnippet(UUID.randomUUID(), jwt));
    }

    @Test
    void streamsATestAsAnInteractiveSessionFedWithItsInputs() {
        TestSnippets test = created();
        when(tests.findById(test.getId())).thenReturn(Optional.of(test));
        when(assets.getSnippet(id)).thenReturn(ResponseEntity.ok("println(1);"));
        when(engine.startInteractive(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new StartInteractiveResponse("s1")));
        TestToRunDTO run = new TestToRunDTO(test.getId(), id);

        TestRunStartDTO started = service.startTestRun(run, jwt);

        assertEquals(new TestRunStartDTO("s1", List.of("Hola Ana")), started);
        ArgumentCaptor<StartInteractiveRequest> sent =
                ArgumentCaptor.forClass(StartInteractiveRequest.class);
        verify(engine).startInteractive(sent.capture(), eq("t"));
        assertEquals(List.of("Ana"), sent.getValue().inputs());
        assertEquals(Map.of("NOMBRE", "Ana"), sent.getValue().envs());

        when(engine.startInteractive(any(), anyString()))
                .thenReturn(ResponseEntity.status(503).build());
        assertThrows(RuntimeException.class, () -> service.startTestRun(run, jwt));
        assertThrows(
                RuntimeException.class,
                () -> service.startTestRun(new TestToRunDTO(UUID.randomUUID(), id), jwt));
    }

    @Test
    void runsATestThroughTheEngine() {
        TestSnippets test = created();
        when(tests.findById(test.getId())).thenReturn(Optional.of(test));
        when(assets.getSnippet(id)).thenReturn(ResponseEntity.ok("println(1);"));
        TestResponseDTO passed =
                new TestResponseDTO(List.of("Hola Ana"), List.of(), SnippetStatus.PASSED);
        when(engine.test(any(), eq("t"))).thenReturn(ResponseEntity.ok(passed));
        TestToRunDTO run = new TestToRunDTO(test.getId(), id);
        assertEquals(passed, service.runTestCase(run, jwt));

        when(engine.test(any(), anyString()))
                .thenReturn(ResponseEntity.internalServerError().build());
        assertThrows(RuntimeException.class, () -> service.runTestCase(run, jwt));
        when(assets.getSnippet(id)).thenReturn(ResponseEntity.ok(""));
        assertThrows(RuntimeException.class, () -> service.runTestCase(run, jwt));
        assertThrows(
                RuntimeException.class,
                () -> service.runTestCase(new TestToRunDTO(test.getId(), UUID.randomUUID()), jwt));
    }

    @Test
    void anEditRunsEveryTestInTheBackground() {
        TestSnippets test = created();
        when(tests.findAllBySnippetId(id)).thenReturn(List.of(test));
        service.runAllTestsForSnippet(id, jwt);
        verify(producer).publish(any());

        when(tests.findAllBySnippetId(id)).thenReturn(List.of());
        service.runAllTestsForSnippet(id, "ana");
        verify(producer).publish(any());
    }
}
