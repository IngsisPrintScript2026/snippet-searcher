package com.ingsis.snippetManager.parserversion;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ParserVersionStateRepository extends JpaRepository<ParserVersionState, String> {
}
