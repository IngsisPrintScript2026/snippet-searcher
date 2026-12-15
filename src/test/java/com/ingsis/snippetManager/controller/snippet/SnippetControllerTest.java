package com.ingsis.snippetManager.controller.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.dto.snippet.RequestFileDTO;
import com.ingsis.snippetManager.dto.snippet.RequestSnippetDTO;
import com.ingsis.snippetManager.dto.snippet.ShareDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.exception.AlreadySharedException;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.service.snippet.SnippetDeletionService;
import com.ingsis.snippetManager.service.snippet.SnippetFileReader;
import com.ingsis.snippetManager.service.snippet.SnippetService;
import com.ingsis.snippetManager.service.snippet.SnippetShareService;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;

class SnippetControllerTest {

    private final SnippetService service = mock(SnippetService.class);
    private final SnippetDeletionService deletion = mock(SnippetDeletionService.class);
    private final SnippetShareService sharing = mock(SnippetShareService.class);
    private final SnippetController controller =
            new SnippetController(
                    service, deletion, sharing, new Converter(), new SnippetFileReader());
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID id = UUID.randomUUID();
    private final RequestSnippetDTO text =
            new RequestSnippetDTO("hola", "d", "printscript", "1.0", "println(1);");
    private final RequestFileDTO file =
            new RequestFileDTO(
                    "hola",
                    "d",
                    "printscript",
                    "1.0",
                    new MockMultipartFile(
                            "file", "hola.pisp", "text/plain", "println(1);".getBytes()));

    private static SnippetResponseDTO result(String status) {
        return new SnippetResponseDTO(
                UUID.randomUUID(), "hola", "printscript", "1.0", "ana", "", status, null);
    }

    @Test
    void createAnswers200422403Or400() throws Exception {
        when(service.createSnippet(any(), eq(jwt), eq(AuthorizationActions.ALL), anyString()))
                .thenReturn(result("PENDING"))
                .thenReturn(result("FAILED"))
                .thenThrow(new NoSuchElementException())
                .thenThrow(new IllegalStateException());

        assertEquals(HttpStatus.OK, controller.createSnippetFromText(text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.UNPROCESSABLE_ENTITY,
                controller.createSnippetFromFile(file, jwt).getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.createSnippetFromText(text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.createSnippetFromText(text, jwt).getStatusCode());
    }

    @Test
    void updateAnswersTheSameWay() throws Exception {
        when(service.updateSnippet(eq(id), eq(jwt), any(), anyString()))
                .thenReturn(result("PENDING"))
                .thenThrow(new NoSuchElementException())
                .thenThrow(new IllegalStateException());

        assertEquals(
                HttpStatus.OK, controller.updateSnippetFromFile(id, file, jwt).getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN,
                controller.updateSnippetFromText(id, text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.updateSnippetFromText(id, text, jwt).getStatusCode());
    }

    @Test
    void anInvalidFileIsAnswered400WithTheReason() {
        RequestFileDTO javascript =
                new RequestFileDTO(
                        "hola",
                        "d",
                        "printscript",
                        "1.0",
                        new MockMultipartFile("file", "hola.js", "text/plain", "x".getBytes()));
        ResponseEntity<SnippetResponseDTO> created =
                controller.createSnippetFromFile(javascript, jwt);
        assertEquals(HttpStatus.BAD_REQUEST, created.getStatusCode());
        assertEquals(
                "A .js file is not a PrintScript snippet (expected .pisp)",
                created.getBody().error());

        RequestFileDTO empty =
                new RequestFileDTO(
                        null,
                        null,
                        null,
                        null,
                        new MockMultipartFile("file", "a.pisp", "text/plain", new byte[0]));
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.updateSnippetFromFile(id, empty, jwt).getStatusCode());
    }

    @Test
    void sharesAndDeletes() throws Exception {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(sharing.shareSnippet(id, jwt, share))
                .thenReturn(result("PASSED"))
                .thenThrow(new SecurityException())
                .thenThrow(new NoSuchElementException())
                .thenThrow(new AlreadySharedException())
                .thenThrow(new IllegalStateException("permissions down"));
        assertEquals(HttpStatus.OK, controller.shareSnippet(jwt, share, id).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.shareSnippet(jwt, share, id).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST, controller.shareSnippet(jwt, share, id).getStatusCode());
        var conflict = controller.shareSnippet(jwt, share, id);
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        assertEquals(
                Map.of("error", "That user already has access to this snippet"),
                conflict.getBody());
        assertEquals(
                HttpStatus.BAD_GATEWAY, controller.shareSnippet(jwt, share, id).getStatusCode());

        when(deletion.deleteSnippet(id, jwt)).thenReturn(ResponseEntity.ok("borrado"));
        assertEquals("borrado", controller.deleteSnippet(id, jwt).getBody());
    }
}
