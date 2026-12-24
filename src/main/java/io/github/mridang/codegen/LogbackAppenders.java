package io.github.mridang.codegen;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import java.util.Iterator;
import org.slf4j.LoggerFactory;

/** The part of the logging that needs logback. It is loaded only when logback is what writes the log. */
final class LogbackAppenders {

    private LogbackAppenders() {
    }

    /**
     * Makes a logger write where the upstream generator writes.
     *
     * @param logger a logback logger
     * @return the logger
     */
    static org.slf4j.Logger borrow(org.slf4j.Logger logger) {
        if (!(logger instanceof Logger own) || !(LoggerFactory.getLogger("org.openapitools") instanceof Logger parent)) {
            return logger;
        }
        final Iterator<Appender<ILoggingEvent>> appenders = parent.iteratorForAppenders();
        while (appenders.hasNext()) {
            own.addAppender(appenders.next());
        }
        if (parent.getLevel() != null) {
            own.setLevel(parent.getLevel());
        }
        own.setAdditive(false);
        return own;
    }
}
