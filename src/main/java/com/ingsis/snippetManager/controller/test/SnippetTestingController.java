package com.ingsis.snippetManager.controller.test;

import com.ingsis.snippetManager.dto.engine.response.TestResponseDTO;
import com.ingsis.snippetManager.dto.test.GetTestDTO;
import com.ingsis.snippetManager.dto.test.TestDTO;
import com.ingsis.snippetManager.dto.test.TestRunStartDTO;
import com.ingsis.snippetManager.dto.test.TestToRunDTO;
import com.ingsis.snippetManager.dto.test.UpdateDTO;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.service.test.TestRunService;
import com.ingsis.snippetManager.service.test.TestingService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/test")
public class SnippetTestingController {

    private final TestingService testSnippetService;
    private final TestRunService testRunService;

    public SnippetTestingController(
            TestingService testSnippetService, TestRunService testRunService) {
        this.testSnippetService = testSnippetService;
        this.testRunService = testRunService;
    }

    @PostMapping("/create")
    public ResponseEntity<GetTestDTO> testCreateSnippets(
            @AuthenticationPrincipal Jwt jwt, @RequestBody TestDTO testDTO) {
        try {
            TestSnippets created = testSnippetService.createTestSnippets(testDTO, jwt);
            GetTestDTO response = testSnippetService.convertToGetDTO(created);
            return ResponseEntity.ok(response);
        } catch (RuntimeException a) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @PutMapping("/update")
    public ResponseEntity<GetTestDTO> testUpdateSnippets(
            @AuthenticationPrincipal Jwt jwt, @RequestBody UpdateDTO dto) {
        try {
            TestSnippets updated = testSnippetService.updateTest(dto, jwt);
            GetTestDTO response = testSnippetService.convertToGetDTO(updated);
            return ResponseEntity.ok(response);
        } catch (SecurityException a) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping()
    public ResponseEntity<List<GetTestDTO>> getSnippetTests(
            @AuthenticationPrincipal Jwt jwt, @RequestParam UUID snippetId) {
        try {
            List<GetTestDTO> getTest = testSnippetService.getTestsBySnippetIds(snippetId, jwt);
            return ResponseEntity.ok(getTest);
        } catch (Exception e) {
            return ResponseEntity.ok(List.of());
        }
    }

    @GetMapping("/{testId}")
    public ResponseEntity<UUID> getSnippetIdByTestId(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID testId) {
        return ResponseEntity.ok(testSnippetService.getTest(testId).getSnippetId());
    }

    @DeleteMapping()
    public ResponseEntity<String> deleteParticularTest(
            @AuthenticationPrincipal Jwt jwt, @RequestParam UUID testId) {
        try {
            testSnippetService.deleteTest(testId);
            return ResponseEntity.ok("Test deleted successfully");
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        }
    }

    @DeleteMapping("/delete")
    public ResponseEntity<String> deleteTests(
            @AuthenticationPrincipal Jwt jwt, @RequestParam UUID snippetId) {
        try {
            testSnippetService.deleteTestsBySnippet(snippetId, jwt);
            return ResponseEntity.ok("Test deleted successfully");
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        }
    }

    @PostMapping("/run")
    public ResponseEntity<TestResponseDTO> runTestCase(
            @AuthenticationPrincipal Jwt jwt, @RequestBody TestToRunDTO testToRunDTO) {
        return ResponseEntity.ok(testRunService.runTestCase(testToRunDTO, jwt));
    }

    @PostMapping("/run/stream")
    public ResponseEntity<TestRunStartDTO> startTestRun(
            @AuthenticationPrincipal Jwt jwt, @RequestBody TestToRunDTO testToRunDTO) {
        return ResponseEntity.ok(testRunService.startTestRun(testToRunDTO, jwt));
    }
}
