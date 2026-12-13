package com.ingsis.snippetManager.snippet;

import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.response.LanguageDTO;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The languages a snippet can be written in and their versions, as the engine reports them: the UI
 * builds its language and version selectors from here instead of hardcoding them.
 */
@RestController
public class LanguageController {

    private final EngineService engineService;

    public LanguageController(EngineService engineService) {
        this.engineService = engineService;
    }

    @GetMapping("/snippet/languages")
    public ResponseEntity<List<LanguageDTO>> languages(@AuthenticationPrincipal Jwt jwt) {
        return engineService.languages(jwt.getTokenValue());
    }
}
