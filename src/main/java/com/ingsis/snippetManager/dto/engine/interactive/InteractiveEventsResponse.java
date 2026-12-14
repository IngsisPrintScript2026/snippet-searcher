package com.ingsis.snippetManager.dto.engine.interactive;

import java.util.List;

public record InteractiveEventsResponse(
        List<InteractiveEventDTO> events, long next, boolean finished) {}
