package io.github.abdullahwajahat.fileeditor.console;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.config.Configurator;
import org.junit.jupiter.api.Test;

/** Uses the real log4j, the same way the server does. */
class ConsoleAppenderTest {
    @Test
    void passesOnWhatTheConsoleShowsUntilStopped() {
        Configurator.setRootLevel(Level.DEBUG);
        Logger logger = LogManager.getLogger("SomePlugin");
        List<String> lines = new ArrayList<>();
        Runnable stop = ConsoleAppender.attach(lines::add);
        try {
            logger.info("Hello {}", "there");
            logger.debug("not shown in the console");
            logger.warn("careful");
            logger.error("broken", new IllegalStateException("why"));
        } finally {
            stop.run();
        }
        logger.info("after");
        assertEquals(List.of("Hello there", "[WARN] careful",
                "[ERROR] broken\njava.lang.IllegalStateException: why"), lines);
    }
}
