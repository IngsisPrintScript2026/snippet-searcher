package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.engine.dto.response.LanguageDTO;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class LanguageControllerTest {

    @Test
    void forwardsTheEngineLanguagesWithTheUserToken() {
        EngineService engine = mock(EngineService.class);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("t");
        List<LanguageDTO> languages =
                List.of(
                        new LanguageDTO(
                                "PRINTSCRIPT", "PrintScript", "pisp", List.of("1.0"), "1.0"));
        when(engine.languages("t")).thenReturn(ResponseEntity.ok(languages));

        assertEquals(languages, new LanguageController(engine).languages(jwt).getBody());
    }
}
