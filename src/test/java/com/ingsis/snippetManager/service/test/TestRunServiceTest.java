package com.ingsis.snippetManager.service.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.dto.engine.response.TestResponseDTO;
import com.ingsis.snippetManager.dto.test.TestDTO;
import com.ingsis.snippetManager.dto.test.TestRunStartDTO;
import com.ingsis.snippetManager.dto.test.TestToRunDTO;
import com.ingsis.snippetManager.messaging.producer.TestRequestProducer;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.repository.test.TestSnippetsRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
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

class TestRunServiceTest {

    private final SnippetRepository snippets = mock(SnippetRepository.class);
    private final AssetClient assets = mock(AssetClient.class);
    private final TestSnippetsRepository tests = mock(TestSnippetsRepository.class);
    private final PermissionClient permissions = mock(PermissionClient.class);
    private final TestRequestProducer producer = mock(TestRequestProducer.class);
    private final EngineClient engine = mock(EngineClient.class);
    private final SnippetAccess access = new SnippetAccess(permissions);
    private final TestingService service = new TestingService(snippets, tests, access);
    private final TestRunService runs =
            new TestRunService(snippets, assets, tests, access, producer, engine);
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
    void streamsATestAsAnInteractiveSessionFedWithItsInputs() {
        TestSnippets test = created();
        when(tests.findById(test.getId())).thenReturn(Optional.of(test));
        when(assets.getSnippet(id)).thenReturn(ResponseEntity.ok("println(1);"));
        when(engine.startInteractive(any(), eq("t")))
                .thenReturn(ResponseEntity.ok(new StartInteractiveResponse("s1")));
        TestToRunDTO run = new TestToRunDTO(test.getId(), id);

        TestRunStartDTO started = runs.startTestRun(run, jwt);

        assertEquals(new TestRunStartDTO("s1", List.of("Hola Ana")), started);
        ArgumentCaptor<StartInteractiveRequest> sent =
                ArgumentCaptor.forClass(StartInteractiveRequest.class);
        verify(engine).startInteractive(sent.capture(), eq("t"));
        assertEquals(List.of("Ana"), sent.getValue().inputs());
        assertEquals(Map.of("NOMBRE", "Ana"), sent.getValue().envs());

        when(engine.startInteractive(any(), anyString()))
                .thenReturn(ResponseEntity.status(503).build());
        assertThrows(RuntimeException.class, () -> runs.startTestRun(run, jwt));
        assertThrows(
                RuntimeException.class,
                () -> runs.startTestRun(new TestToRunDTO(UUID.randomUUID(), id), jwt));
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
        assertEquals(passed, runs.runTestCase(run, jwt));

        when(engine.test(any(), anyString()))
                .thenReturn(ResponseEntity.internalServerError().build());
        assertThrows(RuntimeException.class, () -> runs.runTestCase(run, jwt));
        when(assets.getSnippet(id)).thenReturn(ResponseEntity.ok(""));
        assertThrows(RuntimeException.class, () -> runs.runTestCase(run, jwt));
        assertThrows(
                RuntimeException.class,
                () -> runs.runTestCase(new TestToRunDTO(test.getId(), UUID.randomUUID()), jwt));
    }

    @Test
    void anEditRunsEveryTestInTheBackground() {
        TestSnippets test = created();
        when(tests.findAllBySnippetId(id)).thenReturn(List.of(test));
        runs.runAllTestsForSnippet(id, jwt);
        verify(producer).publish(any());

        when(tests.findAllBySnippetId(id)).thenReturn(List.of());
        runs.runAllTestsForSnippet(id, "ana");
        verify(producer).publish(any());
    }
}
