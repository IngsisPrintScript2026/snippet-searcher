package com.ingsis.snippetManager.parserversion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reads the parser version the engine announces in Redis and triggers the revalidation when it
 * changes.
 */
@Component
@Profile("!test")
public class ParserVersionWatcher {

    private static final Logger logger = LoggerFactory.getLogger(ParserVersionWatcher.class);
    private static final String LANGUAGE = "printscript";
    private static final String INITIAL_DELAY = "${parser.check-initial-delay-ms:15000}";
    private static final String DELAY = "${parser.check-delay-ms:60000}";

    private final StringRedisTemplate redis;
    private final ParserRevalidationService revalidation;
    private final String versionKey;

    public ParserVersionWatcher(
            StringRedisTemplate redis,
            ParserRevalidationService revalidation,
            @Value("${parser.version-key:printscript:parser-version}") String versionKey) {
        this.redis = redis;
        this.revalidation = revalidation;
        this.versionKey = versionKey;
    }

    @Scheduled(initialDelayString = INITIAL_DELAY, fixedDelayString = DELAY)
    public void run() {
        try {
            revalidation.revalidateIfChanged(LANGUAGE, redis.opsForValue().get(versionKey));
        } catch (RuntimeException e) {
            // Redis or the database down: the next run retries.
            logger.warn("Could not check the parser version: {}", e.getMessage());
        }
    }
}
