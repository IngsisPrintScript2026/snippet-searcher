package com.ingsis.snippetManager.repository.test;

import com.ingsis.snippetManager.model.test.TestCaseExpectedOutput;
import com.ingsis.snippetManager.model.test.TestSnippets;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TestCaseExpectedOutputRepository
        extends JpaRepository<TestCaseExpectedOutput, UUID> {

    public void deleteAllByTestSnippet(TestSnippets testSnippet);
}
