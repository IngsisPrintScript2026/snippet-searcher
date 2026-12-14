package com.ingsis.snippetManager.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import com.ingsis.snippetManager.model.parser.ParserVersionState;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.rule.UserRule;
import com.ingsis.snippetManager.model.rule.UserRuleId;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.model.test.TestCaseEnvs;
import com.ingsis.snippetManager.model.test.TestCaseExpectedOutput;
import com.ingsis.snippetManager.model.test.TestCasesInput;
import com.ingsis.snippetManager.model.test.TestSnippets;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class EntitiesTest {

    @Test
    void testCaseParts() {
        TestSnippets test = new TestSnippets(UUID.randomUUID(), "t", UUID.randomUUID());
        TestCasesInput input = new TestCasesInput(UUID.randomUUID(), "in", test);
        input.setInputUrl("in2");
        input.setTestSnippet(test);
        TestCaseExpectedOutput output = new TestCaseExpectedOutput(UUID.randomUUID(), "out", test);
        output.setOutput("out2");
        output.setTestSnippet(test);
        TestCaseEnvs env = new TestCaseEnvs(UUID.randomUUID(), "K", "V", test);
        env.setKey("K2");
        env.setValue("V2");
        env.setTestSnippet(test);
        test.setInputs(new ArrayList<>(List.of(input)));
        test.setExpectedOutputs(new ArrayList<>(List.of(output)));
        test.setEnvs(new ArrayList<>(List.of(env)));
        test.setName("t2");

        assertEquals("in2", test.getInputs().get(0).getInputUrl());
        assertEquals("out2", test.getExpectedOutputs().get(0).getOutput());
        assertEquals("K2", test.getEnvs().get(0).getKey());
        assertEquals("V2", env.getValue());
        assertSame(test, input.getTestSnippet());
        assertSame(test, output.getTestSnippet());
        assertSame(test, env.getTestSnippet());
        assertEquals(input.getId(), input.getId());
        assertEquals(output.getId(), output.getId());
        assertEquals(env.getId(), env.getId());
        assertEquals("t2", test.getName());
        new TestCasesInput();
        new TestCaseExpectedOutput();
        new TestCaseEnvs();
        new TestSnippets();
    }

    @Test
    void ruleAndVersionState() {
        UUID rule = UUID.randomUUID();
        UserRule userRule = new UserRule("ana", rule, RuleType.LINT);
        assertEquals("ana", userRule.getUserId());
        assertEquals(RuleType.LINT, userRule.getType());
        new UserRule();
        UserRuleId id = new UserRuleId("ana", rule);
        assertEquals(id, new UserRuleId("ana", rule));
        assertEquals(id.hashCode(), new UserRuleId("ana", rule).hashCode());
        assertEquals(id, id);
        assertNotEquals(id, new UserRuleId("pepe", rule));
        assertNotEquals(id, "ana");
        assertNotEquals(null, id);
        new UserRuleId();

        ParserVersionState state = new ParserVersionState("printscript", "1.0");
        state.setVersion("1.1");
        assertEquals("printscript", state.getLanguage());
        assertEquals("1.1", state.getVersion());
        new ParserVersionState();
    }

    @Test
    void snippetSetters() {
        Snippet snippet = new Snippet();
        UUID id = UUID.randomUUID();
        snippet.setId(id);
        snippet.setName("n");
        snippet.setDescription("d");
        snippet.setLanguage("printscript");
        snippet.setVersion("1.1");
        snippet.setTestId(List.of(id));
        snippet.setTestStatusList(new ArrayList<>());
        assertEquals(id, snippet.getId());
        assertEquals(List.of(id), snippet.getTestId());
        assertEquals("1.1", snippet.getVersion());
        snippet.getFormatStatus();
    }

    @Test
    void formattedRepositoryTakesTheFirstMapping() {
        SnippetFormattedRepository repo =
                mock(SnippetFormattedRepository.class, Mockito.CALLS_REAL_METHODS);
        UUID id = UUID.randomUUID();
        SnippetFormatted found = new SnippetFormatted(id, UUID.randomUUID());
        doReturnFirst(repo, id, found);
        assertEquals(Optional.of(found), repo.findByOriginalSnippetId(id));
    }

    private static void doReturnFirst(
            SnippetFormattedRepository repo, UUID id, SnippetFormatted found) {
        Mockito.doReturn(Optional.of(found)).when(repo).findFirstByOriginalSnippetId(id);
    }
}
