package com.ingsis.snippetManager.authentication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

/** Client of the users service (Auth0 behind it). */
class AuthenticationServiceTest {

    private final RestTemplate rest = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
    private final AuthenticationService service = new AuthenticationService("http://auth", rest);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();

    @Test
    void namesAUserOrSaysUnknown() {
        server.expect(requestTo("http://auth/users/ana"))
                .andRespond(withSuccess("Ana", MediaType.TEXT_PLAIN));
        assertEquals("Ana", service.getUserNameById("ana", jwt));
        server.reset();
        server.expect(requestTo("http://auth/users/ana")).andRespond(withServerError());
        assertEquals("Unknown", service.getUserNameById("ana", jwt));
    }

    @Test
    void checksThatAUserExists() {
        server.expect(requestTo("http://auth/users/exists/ana"))
                .andRespond(withSuccess("true", MediaType.APPLICATION_JSON));
        assertTrue(service.userExists("ana", jwt));
        server.reset();
        server.expect(requestTo("http://auth/users/exists/ana")).andRespond(withServerError());
        assertThrows(RuntimeException.class, () -> service.userExists("ana", jwt));
    }
}
