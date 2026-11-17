package com.ingsis.snippetManager.intermediate.engine.supportedRules;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The active formatting rules of a user, keyed with PrintScript's own config keys (see
 * RuleCatalog). Serialized as that plain JSON object: the engine hands it to PrintScript untouched.
 */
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
