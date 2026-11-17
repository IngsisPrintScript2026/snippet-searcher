package com.ingsis.snippetManager.intermediate.permissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

/** Client of the permission service: who can read or edit each snippet. */
class UserPermissionServiceTest {

    private static final String BASE = "http://permission";
    private final RestTemplate rest = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
    private final UserPermissionService service = new UserPermissionService(BASE, rest);
    private final UUID snippet = UUID.randomUUID();

    @Test
    void createsAPermissionWithTheUserToken() {
        server.expect(requestTo(BASE + "/permissions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer t"))
                .andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));
        assertEquals(
                "ok", service.createUser("ana", AuthorizationActions.ALL, snippet, "t").getBody());

        server.reset();
        server.expect(requestTo(BASE + "/permissions")).andRespond(withBadRequest().body("mal"));
        assertEquals(
                HttpStatus.BAD_REQUEST,
                service.createUser("ana", AuthorizationActions.READ, snippet, "t").getStatusCode());

        server.reset();
        server.expect(requestTo(BASE + "/permissions")).andRespond(withServerError());
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                service.createUser("ana", AuthorizationActions.READ, snippet, "t").getStatusCode());
    }

    @Test
    void listsTheSnippetsOfAUserOrNoneIfTheServiceFails() {
        server.expect(requestTo(BASE + "/permissions/getSnippets?userId=ana"))
                .andRespond(withSuccess("[\"" + snippet + "\"]", MediaType.APPLICATION_JSON));
        assertEquals(
                List.of(snippet), service.getUserSnippets("ana", AuthorizationActions.ALL, "t"));

        server.reset();
        server.expect(requestTo(BASE + "/permissions/getSnippets?userId=ana"))
                .andRespond(withServerError());
        assertTrue(service.getUserSnippets("ana", AuthorizationActions.ALL, "t").isEmpty());
    }

    @Test
    void updatesAndDeletesPermissions() {
        server.expect(requestTo(BASE + "/permissions/update")).andRespond(withSuccess());
        assertTrue(service.updateUserAuthorization("ana", AuthorizationActions.READ, snippet, "t"));
        server.reset();
        server.expect(requestTo(BASE + "/permissions/update")).andRespond(withServerError());
        assertFalse(
                service.updateUserAuthorization("ana", AuthorizationActions.READ, snippet, "t"));

        server.reset();
        server.expect(requestTo(BASE + "/permissions/delete?userId=ana"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess("borrado", MediaType.TEXT_PLAIN));
        assertEquals("borrado", service.deleteUserAuthorization("ana", snippet, "t").getBody());
        server.reset();
        server.expect(requestTo(BASE + "/permissions/delete?userId=ana"))
                .andRespond(withServerError());
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                service.deleteUserAuthorization("ana", snippet, "t").getStatusCode());

        server.reset();
        server.expect(requestTo(BASE + "/permissions"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess("todos", MediaType.TEXT_PLAIN));
        assertEquals("todos", service.deleteSnippetUserAuthorization(snippet, "t").getBody());
        server.reset();
        server.expect(requestTo(BASE + "/permissions")).andRespond(withServerError());
        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                service.deleteSnippetUserAuthorization(snippet, "t").getStatusCode());
    }

    @Test
    void findsTheOwnerOfASnippet() {
        server.expect(requestTo(BASE + "/permissions?snippetId=" + snippet))
                .andRespond(withSuccess("ana", MediaType.TEXT_PLAIN));
        assertEquals("ana", service.getUserIdBySnippetId(snippet, "t"));

        server.reset();
        server.expect(requestTo(BASE + "/permissions?snippetId=" + snippet))
                .andRespond(withSuccess("", MediaType.TEXT_PLAIN));
        assertThrows(RuntimeException.class, () -> service.getUserIdBySnippetId(snippet, "t"));
    }
}
