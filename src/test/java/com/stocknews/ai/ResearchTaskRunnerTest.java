package com.stocknews.ai;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ResearchTaskRunnerTest {

    @Test
    void aSlowAnalysisDoesNotHoldUpTheNext() throws InterruptedException {
        ResearchTaskRunner runner = new ResearchTaskRunner();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch second = new CountDownLatch(1);
        try {
            runner.run(() -> {
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            runner.run(second::countDown);

            assertTrue(second.await(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            runner.shutDown();
        }
    }
}
