package com.ingsis.snippetManager.controller.snippet;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.response.LanguageDTO;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LanguageController {

    private final EngineClient engineClient;

    public LanguageController(EngineClient engineClient) {
        this.engineClient = engineClient;
    }

    @GetMapping("/snippet/languages")
    public ResponseEntity<List<LanguageDTO>> languages(@AuthenticationPrincipal Jwt jwt) {
        return engineClient.languages(jwt.getTokenValue());
    }
}
