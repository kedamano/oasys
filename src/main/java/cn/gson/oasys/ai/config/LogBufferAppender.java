package cn.gson.oasys.ai.config;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;

/**
 * Logback appender that forwards WARN/ERROR events into {@link LogBuffer} for
 * the admin system monitor. Failures inside the appender are swallowed so
 * logging can never be disrupted.
 */
public class LogBufferAppender extends AppenderBase<ILoggingEvent> {

    @Override
    protected void append(ILoggingEvent event) {
        if (event == null || event.getLevel() == null) {
            return;
        }
        try {
            if (!event.getLevel().isGreaterOrEqual(ch.qos.logback.classic.Level.WARN)) {
                return;
            }
            LogBuffer.add(event.getLevel().toString(), event.getLoggerName(), event.getFormattedMessage(), event.getTimeStamp());
        } catch (Exception ignored) {
            // never break logging
        }
    }
}
