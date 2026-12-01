package io.github.abdullahwajahat.fileeditor.console;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        Logger plugin = LogManager.getLogger("SomePlugin");
        ConsoleLog log = new ConsoleLog();
        Runnable stop = ConsoleAppender.attach(log::add);
        try {
            plugin.info("Hello {}", "there");
            plugin.debug("not shown in the console");
            plugin.warn("careful");
            LogManager.getLogger("net.minecraft.server.MinecraftServer").info("Done");
            LogManager.getRootLogger().error("broken", new IllegalStateException("why"));
        } finally {
            stop.run();
        }
        plugin.info("after");
        assertEquals(List.of("INFO [SomePlugin] Hello there", "WARN [SomePlugin] careful", "INFO Done",
                        "ERROR broken", "ERROR java.lang.IllegalStateException: why"),
                log.since(0).stream().map(l -> l.level() + " " + l.text()).toList());
    }
}
