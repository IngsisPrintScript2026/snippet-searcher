package com.ingsis.snippetManager.service.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.dto.test.TestDTO;
import com.ingsis.snippetManager.dto.test.UpdateDTO;
import com.ingsis.snippetManager.messaging.producer.TestRequestProducer;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.repository.test.TestSnippetsRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import jakarta.persistence.EntityNotFoundException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class TestingServiceFlowsTest {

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
}
