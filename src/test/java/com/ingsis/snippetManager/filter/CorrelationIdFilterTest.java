package com.ingsis.snippetManager.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    private String seenWith(MockHttpServletRequest request) throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> seen.set(MDC.get("correlationId")));
        return seen.get();
    }

    @Test
    void keepsTheIncomingIdOrCreatesOne() throws Exception {
        MockHttpServletRequest withId = new MockHttpServletRequest();
        withId.addHeader("X-Correlation-Id", "abc");
        assertEquals("abc", seenWith(withId));
        assertNotNull(seenWith(new MockHttpServletRequest()));
        assertNull(MDC.get("correlationId"));
    }
}
