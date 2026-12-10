package com.rslima.ricash.telemetry;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import com.rslima.ricash.logging.RequestLogFilter;
import com.rslima.ricash.logging.UserLogFilter;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

/**
 * Sends every log line to the OTLP log exporter as well as the console, with
 * the trace and span ids of the request or job that logged it.
 *
 * <p>The appender is attached to the root logger in code rather than in a
 * {@code logback-spring.xml}, which would replace Boot's own console setup
 * (the dev pattern, the prod ECS JSON). Console output stays exactly as it was.
 */
@Component
@ConditionalOnBooleanProperty("management.logging.export.otlp.enabled")
public class OpenTelemetryLogExport implements InitializingBean, DisposableBean {

    /**
     * MDC entries copied onto each record, as on the console. Trace context
     * travels separately; the job name is the schedulers' {@code job} key.
     */
    static final String MDC_KEYS = String.join(",", RequestLogFilter.REQUEST_ID, UserLogFilter.USER, "job");

    private final OpenTelemetry openTelemetry;
    private OpenTelemetryAppender appender;

    public OpenTelemetryLogExport(OpenTelemetry openTelemetry) {
        this.openTelemetry = openTelemetry;
    }

    @Override
    public void afterPropertiesSet() {
        final var context = (LoggerContext) LoggerFactory.getILoggerFactory();
        appender = new OpenTelemetryAppender();
        appender.setName("OTLP");
        appender.setContext(context);
        appender.setOpenTelemetry(openTelemetry);
        appender.setMdcAttributesIncluded(MDC_KEYS);
        // SLF4J key-value pairs (e.g. a client error's stack) become attributes,
        // as they become fields in the prod JSON log.
        appender.setCaptureKeyValuePairAttributes(true);
        appender.start();
        root(context).addAppender(appender);
    }

    @Override
    public void destroy() {
        root((LoggerContext) LoggerFactory.getILoggerFactory()).detachAppender(appender);
        appender.stop();
    }

    private static Logger root(LoggerContext context) {
        return context.getLogger(Logger.ROOT_LOGGER_NAME);
    }
}
