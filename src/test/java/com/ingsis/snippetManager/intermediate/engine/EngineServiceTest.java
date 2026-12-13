package com.ingsis.snippetManager.intermediate.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.request.FormatRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.LintRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.RunSnippetRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.request.SimpleRunSnippet;
import com.ingsis.snippetManager.intermediate.engine.dto.request.TestRequestDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.response.LanguageDTO;
import com.ingsis.snippetManager.intermediate.engine.supportedLanguage.SupportedLanguage;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.FormatterSupportedRules;
import com.ingsis.snippetManager.intermediate.engine.supportedRules.LintSupportedRules;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

/** Client of the engine: every call carries the user's token. */
class EngineServiceTest {

    private static final SupportedLanguage PS = SupportedLanguage.PRINTSCRIPT;
    private final RestTemplate rest = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
    private final EngineService engine = new EngineService("http://engine", rest);
    private final UUID id = UUID.randomUUID();

    private void answers(String path, String json) {
        server.reset();
        server.expect(requestTo("http://engine" + path))
                .andExpect(header("Authorization", "Bearer t"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @Test
    void runEndpoints() {
        answers("/run/execute", "{\"outputs\":[\"1\"],\"errors\":[]}");
        assertEquals(
                List.of("1"),
                engine.execute(new RunSnippetRequestDTO(id, PS, List.of(), "1.0", Map.of()), "t")
                        .getBody()
                        .outputs());
        answers("/run/format", "\"" + id + "\"");
        assertEquals(
                id,
                engine.format(
                                new FormatRequestDTO(
                                        id, id, "1.0", PS, new FormatterSupportedRules(Map.of())),
                                "t")
                        .getBody());
        answers("/run/analyze", "{\"message\":null,\"valid\":true}");
        assertEquals(
                true,
                engine.analyze(
                                new LintRequestDTO(id, PS, "1.0", new LintSupportedRules(Map.of())),
                                "t")
                        .getBody()
                        .valid());
        answers("/run/validate", "{\"message\":\"x\",\"valid\":false}");
        assertEquals(
                false, engine.validate(new SimpleRunSnippet(id, PS, "1.0"), "t").getBody().valid());
        answers("/run/test", "{\"outputs\":[],\"errors\":[],\"status\":\"PASSED\"}");
        assertEquals(
                HttpStatus.OK,
                engine.test(new TestRequestDTO(id, List.of(), List.of(), PS, "1.0", Map.of()), "t")
                        .getStatusCode());
    }

    @Test
    void engineErrorsBecomeStatuses() {
        server.expect(requestTo("http://engine/run/validate")).andRespond(withBadRequest());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                engine.validate(new SimpleRunSnippet(id, PS, "1.0"), "t").getStatusCode());
        server.reset();
        server.expect(requestTo("http://engine/run/validate")).andRespond(withServerError());
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                engine.validate(new SimpleRunSnippet(id, PS, "1.0"), "t").getStatusCode());
    }

    @Test
    void listsTheLanguagesOfTheEngine() {
        answers(
                "/languages",
                "[{\"language\":\"PRINTSCRIPT\",\"name\":\"PrintScript\",\"extension\":\"pisp\","
                        + "\"versions\":[\"1.0\",\"1.1\"],\"defaultVersion\":\"1.1\"}]");
        LanguageDTO printScript = engine.languages("t").getBody().get(0);
        assertEquals("pisp", printScript.extension());
        assertEquals(List.of("1.0", "1.1"), printScript.versions());

        server.reset();
        server.expect(requestTo("http://engine/languages")).andRespond(withServerError());
        var failed = engine.languages("t");
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, failed.getStatusCode());
        assertEquals(List.of(), failed.getBody());
    }

    @Test
    void interactiveKeepsTheEngineStatusAndSays503WhenUnreachable() {
        answers("/run/interactive", "{\"sessionId\":\"s1\"}");
        assertEquals(
                "s1",
                engine.startInteractive(new StartInteractiveRequest(id, PS, "1.1", Map.of()), "t")
                        .getBody()
                        .sessionId());
        server.reset();
        server.expect(requestTo("http://engine/run/interactive/s1/events?from=2"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"events\":[],\"next\":2,\"finished\":false}",
                                MediaType.APPLICATION_JSON));
        assertEquals(HttpStatus.OK, engine.interactiveEvents("s1", 2, "t").getStatusCode());
        server.reset();
        server.expect(requestTo("http://engine/run/interactive/s1/input"))
                .andRespond(withStatus(HttpStatus.CONFLICT));
        assertEquals(
                HttpStatus.CONFLICT,
                engine.interactiveInput("s1", new InteractiveInputRequest("Ana", 0L), "t")
                        .getStatusCode());
        server.reset();
        server.expect(requestTo("http://engine/run/interactive/s1/input"))
                .andRespond(
                        request -> {
                            throw new IOException("engine caído");
                        });
        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                engine.interactiveInput("s1", new InteractiveInputRequest("Ana", 1L), "t")
                        .getStatusCode());
    }
}
