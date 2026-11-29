package com.stocknews.research;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Writes analyses one at a time in the background, so a provider's limit answer stops the calls behind it. */
@Component
public class ResearchTaskRunner {
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "research-analysis");
        thread.setDaemon(true);
        return thread;
    });

    public void run(Runnable task) {
        executor.execute(task);
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }
}
