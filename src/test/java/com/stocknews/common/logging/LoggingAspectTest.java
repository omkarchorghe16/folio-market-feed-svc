package com.stocknews.common.logging;

import com.stocknews.sample.SampleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

@ExtendWith(OutputCaptureExtension.class)
class LoggingAspectTest {

    @Test
    void preservesTheReturnValue() {
        assertEquals("quote AAPL", proxy(new SampleService()).quote("AAPL"));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void logsTheFailureOnceAndRethrowsTheOriginalException(CapturedOutput output) {
        IllegalStateException expected = new IllegalStateException("hidden detail");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
                () -> proxy(new SampleService()).fail(expected));

        assertSame(expected, actual);
        assertEquals(1, output.getOut().split("exceptionType=IllegalStateException", -1).length - 1);
        assertFalse(output.getOut().contains("hidden detail"));
        assertNull(MDC.get("requestId"));
    }

    private SampleService proxy(SampleService target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new LoggingAspect());
        return factory.getProxy();
    }
}
