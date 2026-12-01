package io.github.abdullahwajahat.fileeditor.console;

import java.util.function.BiConsumer;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** Passes on everything the server logs at INFO or above, which is what the console shows. */
public final class ConsoleAppender extends AbstractAppender {
    private final BiConsumer<ConsoleLog.Level, String> lines;

    private ConsoleAppender(BiConsumer<ConsoleLog.Level, String> lines) {
        super("FileEditorConsole", null, null, true, Property.EMPTY_ARRAY);
        this.lines = lines;
    }

    /** Starts listening. Run the result to stop. */
    public static Runnable attach(BiConsumer<ConsoleLog.Level, String> lines) {
        Logger root = (Logger) LogManager.getRootLogger();
        ConsoleAppender appender = new ConsoleAppender(lines);
        appender.start();
        root.addAppender(appender);
        return () -> {
            root.removeAppender(appender);
            appender.stop();
        };
    }

    /** Called on whichever thread logs; the event may be reused, so its text is taken right away. */
    @Override
    public void append(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(Level.INFO)) {
            return;
        }
        String text = event.getMessage().getFormattedMessage();
        // Plugins log under their own name; the server's own loggers have class names or none.
        String name = event.getLoggerName();
        if (name != null && !name.isEmpty() && name.indexOf('.') < 0 && !name.equals("Minecraft")) {
            text = "[" + name + "] " + text;
        }
        if (event.getThrown() != null) {
            text += "\n" + event.getThrown();
        }
        lines.accept(event.getLevel().isMoreSpecificThan(Level.ERROR) ? ConsoleLog.Level.ERROR
                : event.getLevel().isMoreSpecificThan(Level.WARN) ? ConsoleLog.Level.WARN
                : ConsoleLog.Level.INFO, text);
    }
}
