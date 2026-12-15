package com.ingsis.snippetManager.filter;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class CorrelationIdInterceptorTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void forwardsTheCurrentCorrelationId() {
        RestTemplate restTemplate = CorrelationIdInterceptor.restTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://permission/x"))
                .andExpect(header("X-Correlation-Id", "abc-123"))
                .andRespond(withSuccess());

        MDC.put("correlationId", "abc-123");
        restTemplate.getForEntity("http://permission/x", String.class);

        server.verify();
    }
}
