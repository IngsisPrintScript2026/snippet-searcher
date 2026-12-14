package com.ingsis.snippetManager.service.test;

import com.ingsis.snippetManager.model.test.TestCaseEnvs;
import com.ingsis.snippetManager.model.test.TestCaseExpectedOutput;
import com.ingsis.snippetManager.model.test.TestCasesInput;
import com.ingsis.snippetManager.model.test.TestSnippets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

final class TestCaseData {

    private TestCaseData() {}

    static void fill(
            TestSnippets test,
            List<String> inputs,
            List<String> outputs,
            Map<String, String> envs) {
        for (String input : inputs) {
            test.getInputs().add(new TestCasesInput(UUID.randomUUID(), input, test));
        }
        for (String output : outputs) {
            test.getExpectedOutputs()
                    .add(new TestCaseExpectedOutput(UUID.randomUUID(), output, test));
        }
        Map<String, String> uniqueEnvs = new LinkedHashMap<>();
        envs.forEach(uniqueEnvs::putIfAbsent);
        uniqueEnvs.forEach(
                (key, value) ->
                        test.getEnvs().add(new TestCaseEnvs(UUID.randomUUID(), key, value, test)));
    }

    static List<String> inputsOf(TestSnippets test) {
        return test.getInputs().stream().map(TestCasesInput::getInputUrl).toList();
    }

    static List<String> outputsOf(TestSnippets test) {
        return test.getExpectedOutputs().stream().map(TestCaseExpectedOutput::getOutput).toList();
    }

    static Map<String, String> envsOf(TestSnippets test) {
        return test.getEnvs() == null
                ? Map.of()
                : test.getEnvs().stream()
                        .collect(Collectors.toMap(TestCaseEnvs::getKey, TestCaseEnvs::getValue));
    }
}
