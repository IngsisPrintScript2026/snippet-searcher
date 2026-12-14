package com.ingsis.snippetManager.client;

import com.ingsis.snippetManager.dto.engine.interactive.InteractiveEventsResponse;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveRequest;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.dto.engine.request.FormatRequestDTO;
import com.ingsis.snippetManager.dto.engine.request.LintRequestDTO;
import com.ingsis.snippetManager.dto.engine.request.RunSnippetRequestDTO;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.request.TestRequestDTO;
import com.ingsis.snippetManager.dto.engine.response.LanguageDTO;
import com.ingsis.snippetManager.dto.engine.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.dto.engine.response.TestResponseDTO;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

@Service
public class EngineClient {

    private final Logger logger = LoggerFactory.getLogger(EngineClient.class);
    private final String engineUrl;
    private final RestTemplate restTemplate;

    @Autowired
    public EngineClient(@Value("${engine.service.base-url}") String engine) {
        this(engine, new RestTemplate());
    }

    EngineClient(String engine, RestTemplate restTemplate) {
        this.engineUrl = engine;
        this.restTemplate = restTemplate;
    }

    private static <T> HttpEntity<T> json(T body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return new HttpEntity<>(body, headers);
    }

    private <T, R> ResponseEntity<R> post(String path, T body, String token, Class<R> clazz) {
        try {
            return ResponseEntity.ok(
                    restTemplate
                            .postForEntity(engineUrl + path, json(body, token), clazz)
                            .getBody());
        } catch (HttpClientErrorException e) {
            logger.error(
                    "Engine error: {} - Status {} - URL {}",
                    e.getMessage(),
                    e.getStatusCode(),
                    engineUrl + path);
            return ResponseEntity.status(e.getStatusCode()).build();

        } catch (Exception e) {
            logger.error("Engine internal error: {} - URL {}", e.getMessage(), engineUrl + path);
            return ResponseEntity.internalServerError().build();
        }
    }

    public ResponseEntity<RunSnippetResponseDTO> execute(RunSnippetRequestDTO dto, String token) {
        return post("/run/execute", dto, token, RunSnippetResponseDTO.class);
    }

    public ResponseEntity<UUID> format(FormatRequestDTO dto, String token) {
        return post("/run/format", dto, token, UUID.class);
    }

    public ResponseEntity<ValidationResult> analyze(LintRequestDTO dto, String token) {
        return post("/run/analyze", dto, token, ValidationResult.class);
    }

    public ResponseEntity<ValidationResult> validate(SimpleRunSnippet dto, String token) {
        return post("/run/validate", dto, token, ValidationResult.class);
    }

    public ResponseEntity<TestResponseDTO> test(TestRequestDTO dto, String token) {
        return post("/run/test", dto, token, TestResponseDTO.class);
    }

    public ResponseEntity<List<LanguageDTO>> languages(String token) {
        ResponseEntity<LanguageDTO[]> response =
                interactive(HttpMethod.GET, "/languages", json(null, token), LanguageDTO[].class);
        LanguageDTO[] body = response.getBody();
        return ResponseEntity.status(response.getStatusCode())
                .body(body == null ? List.of() : List.of(body));
    }

    public ResponseEntity<StartInteractiveResponse> startInteractive(
            StartInteractiveRequest dto, String token) {
        return interactive(
                HttpMethod.POST,
                "/run/interactive",
                json(dto, token),
                StartInteractiveResponse.class);
    }

    public ResponseEntity<InteractiveEventsResponse> interactiveEvents(
            String sessionId, long from, String token) {
        return interactive(
                HttpMethod.GET,
                "/run/interactive/" + sessionId + "/events?from=" + from,
                json(null, token),
                InteractiveEventsResponse.class);
    }

    public ResponseEntity<Void> interactiveInput(
            String sessionId, InteractiveInputRequest dto, String token) {
        return interactive(
                HttpMethod.POST,
                "/run/interactive/" + sessionId + "/input",
                json(dto, token),
                Void.class);
    }

    private <R> ResponseEntity<R> interactive(
            HttpMethod method, String path, HttpEntity<?> request, Class<R> clazz) {
        try {
            ResponseEntity<R> response =
                    restTemplate.exchange(engineUrl + path, method, request, clazz);
            return ResponseEntity.status(response.getStatusCode()).body(response.getBody());
        } catch (HttpStatusCodeException e) {
            logger.warn(
                    "Engine interactive error {} - URL {}", e.getStatusCode(), engineUrl + path);
            return ResponseEntity.status(e.getStatusCode()).build();
        } catch (ResourceAccessException e) {
            logger.warn("Engine unreachable for interactive execution - URL {}", engineUrl + path);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }
}
