package com.stocknews.common.logging;

import com.stocknews.marketdata.india.tapetide.TapetidePausedException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Logs the public methods of controllers, services and other components (clients, notifiers, schedulers):
 * start and completion at DEBUG, slow calls and failures at WARN. Arguments, return values and exception
 * messages are never logged. The stack trace is logged once, where the failure is handled
 * ({@link RequestLoggingFilter} for requests, the scheduler for jobs).
 */
@Aspect
@Component
@Slf4j
public class LoggingAspect {
    static final long SLOW_CALL_MILLIS = 3_000;

    private final ThreadLocal<InvocationContext> invocationContext = new ThreadLocal<>();

    @Around("execution(public * com.stocknews..*(..)) && "
            + "(@within(org.springframework.web.bind.annotation.RestController) "
            + "|| @within(org.springframework.stereotype.Service) "
            + "|| @within(org.springframework.stereotype.Component)) "
            + "&& !@within(org.springframework.boot.context.properties.ConfigurationProperties) "
            + "&& !within(com.stocknews.common.config..*) && !within(com.stocknews.common.logging..*)")
    public Object logInvocation(ProceedingJoinPoint joinPoint) throws Throwable {
        InvocationContext context = invocationContext.get();
        if (context == null) {
            context = new InvocationContext(startRunIdIfMissing());
            invocationContext.set(context);
        }
        context.depth++;

        String method = joinPoint.getSignature().toShortString();
        long startNanos = System.nanoTime();
        log.debug("Started {}", method);
        try {
            Object result = joinPoint.proceed();
            long elapsedMillis = elapsedMillis(startNanos);
            if (elapsedMillis >= SLOW_CALL_MILLIS) {
                log.warn("Slow call {} took {} ms", method, elapsedMillis);
            } else {
                log.debug("Completed {} in {} ms", method, elapsedMillis);
            }
            return result;
        } catch (Throwable exception) {
            // Only the innermost method reports the failure, so the line names where it started.
            if (exception instanceof TapetidePausedException) {
                // No call was made. The pause itself was logged as a warning when it started.
                log.debug("Skipped {}: Tapetide calls are paused", method);
            } else if (context.loggedExceptions.add(exception)) {
                log.warn("Failed {} after {} ms: exceptionType={} origin={}", method, elapsedMillis(startNanos),
                        exception.getClass().getSimpleName(), origin(exception));
            }
            throw exception;
        } finally {
            context.depth--;
            if (context.depth == 0) {
                invocationContext.remove();
                if (context.ownsRunId) {
                    MDC.remove(RequestLoggingFilter.REQUEST_ID_KEY);
                }
            }
        }
    }

    /** Scheduled and startup jobs have no request, so they get their own ID to group their log lines. */
    private boolean startRunIdIfMissing() {
        if (MDC.get(RequestLoggingFilter.REQUEST_ID_KEY) != null) {
            return false;
        }
        MDC.put(RequestLoggingFilter.REQUEST_ID_KEY, "job-" + RequestLoggingFilter.newId());
        return true;
    }

    /** The first stack frame in this application, as File.java:line. */
    private String origin(Throwable exception) {
        for (StackTraceElement frame : exception.getStackTrace()) {
            if (frame.getClassName().startsWith("com.stocknews.") && frame.getLineNumber() > 0) {
                return frame.getFileName() + ":" + frame.getLineNumber();
            }
        }
        return "unknown";
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static final class InvocationContext {
        private final boolean ownsRunId;
        private final Set<Throwable> loggedExceptions = Collections.newSetFromMap(new IdentityHashMap<>());
        private int depth;

        private InvocationContext(boolean ownsRunId) {
            this.ownsRunId = ownsRunId;
        }
    }
}
