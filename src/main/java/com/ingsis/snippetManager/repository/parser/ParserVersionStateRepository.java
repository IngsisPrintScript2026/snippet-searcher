package com.ingsis.snippetManager.repository.parser;

import com.ingsis.snippetManager.model.parser.ParserVersionState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ParserVersionStateRepository extends JpaRepository<ParserVersionState, String> {}
