package com.ingsis.snippetManager.intermediate.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.engine.dto.response.TestResponseDTO;
import com.ingsis.snippetManager.intermediate.test.model.TestSnippets;
import com.ingsis.snippetManager.intermediate.test.model.dto.TestRunStartDTO;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.dto.testing.GetTestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestDTO;
import com.ingsis.snippetManager.snippet.dto.testing.TestToRunDTO;
import com.ingsis.snippetManager.snippet.dto.testing.UpdateDTO;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

/** US #8 and #9: HTTP statuses of the test endpoints. */
class SnippetTestingControllerTest {

    private final TestingService service = mock(TestingService.class);
    private final SnippetTestingController controller = new SnippetTestingController(service);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID snippet = UUID.randomUUID();
    private final TestSnippets test = new TestSnippets(UUID.randomUUID(), "t1", snippet);
    private final GetTestDTO dto =
            new GetTestDTO(test.getId(), snippet, "t1", List.of(), List.of("hola"), Map.of(), null);

    @Test
    void createsAndUpdatesTests() {
        TestDTO create = new TestDTO(snippet, "t1", List.of(), List.of("hola"), Map.of());
        when(service.createTestSnippets(create, jwt))
                .thenReturn(test)
                .thenThrow(new IllegalStateException());
        when(service.convertToGetDTO(test)).thenReturn(dto);
        assertEquals(dto, controller.testCreateSnippets(jwt, create).getBody());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.testCreateSnippets(jwt, create).getStatusCode());

        UpdateDTO update =
                new UpdateDTO(test.getId(), snippet, "t2", List.of(), List.of(), Map.of());
        when(service.updateTest(update, jwt))
                .thenReturn(test)
                .thenThrow(new SecurityException())
                .thenThrow(new IllegalStateException());
        assertEquals(HttpStatus.OK, controller.testUpdateSnippets(jwt, update).getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.testUpdateSnippets(jwt, update).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST, controller.testUpdateSnippets(jwt, update).getStatusCode());
    }

    @Test
    void listsFindsDeletesAndRuns() {
        when(service.getTestsBySnippetIds(snippet, jwt))
                .thenReturn(List.of(dto))
                .thenThrow(new IllegalStateException());
        assertEquals(List.of(dto), controller.getSnippetTests(jwt, snippet).getBody());
        assertTrue(controller.getSnippetTests(jwt, snippet).getBody().isEmpty());

        when(service.getTest(test.getId())).thenReturn(test);
        assertEquals(snippet, controller.getSnippetIdByTestId(jwt, test.getId()).getBody());

        assertEquals(
                HttpStatus.OK, controller.deleteParticularTest(jwt, test.getId()).getStatusCode());
        doThrow(new IllegalStateException("no está")).when(service).deleteTest(any());
        assertEquals(
                HttpStatus.NOT_FOUND,
                controller.deleteParticularTest(jwt, test.getId()).getStatusCode());
        assertEquals(HttpStatus.OK, controller.deleteTests(jwt, snippet).getStatusCode());
        doThrow(new IllegalStateException("no está"))
                .when(service)
                .deleteTestsBySnippet(any(UUID.class), any());
        assertEquals(HttpStatus.NOT_FOUND, controller.deleteTests(jwt, snippet).getStatusCode());

        TestToRunDTO run = new TestToRunDTO(test.getId(), snippet);
        TestResponseDTO passed =
                new TestResponseDTO(List.of("hola"), List.of(), SnippetStatus.PASSED);
        when(service.runTestCase(run, jwt)).thenReturn(passed);
        assertEquals(passed, controller.runTestCase(jwt, run).getBody());

        TestRunStartDTO streamed = new TestRunStartDTO("s1", List.of("hola"));
        when(service.startTestRun(run, jwt)).thenReturn(streamed);
        assertEquals(streamed, controller.startTestRun(jwt, run).getBody());
    }
}
