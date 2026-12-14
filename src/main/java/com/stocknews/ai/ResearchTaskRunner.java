package com.stocknews.ai;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Writes analyses in the background, each on its own thread, so one does not wait for another. Each provider's client
 * limits how many requests it sends at once.
 */
@Component
public class ResearchTaskRunner {
    private final ExecutorService executor =
            Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("research-analysis-", 0).factory());

    public void run(Runnable task) {
        executor.execute(task);
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }
}
