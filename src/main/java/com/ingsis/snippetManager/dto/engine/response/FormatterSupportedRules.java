package com.ingsis.snippetManager.dto.engine.response;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record FormatterSupportedRules(Map<String, Object> config) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public FormatterSupportedRules {
        config =
                config == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(config));
    }

    @JsonValue
    @Override
    public Map<String, Object> config() {
        return config;
    }
}
