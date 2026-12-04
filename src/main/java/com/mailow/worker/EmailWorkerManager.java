package com.mailow.worker;

import com.mailow.config.MailowProperties;
import com.mailow.model.Email;
import com.mailow.service.DeliveryService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Starts N worker threads (mailow.worker.count). Each worker loops: claim a job, deliver it, repeat;
 * when the queue is empty it sleeps for pollIntervalMs. On shutdown, workers finish the email they
 * are currently delivering and then stop.
 */
@Component
public class EmailWorkerManager {

    private static final Logger log = LoggerFactory.getLogger(EmailWorkerManager.class);

    private final DeliveryService deliveryService;
    private final MailowProperties.Worker workerConfig;
    private final List<Thread> workerThreads = new ArrayList<>();
    private volatile boolean running = false;

    public EmailWorkerManager(DeliveryService deliveryService, MailowProperties properties) {
        this.deliveryService = deliveryService;
        this.workerConfig = properties.worker();
    }

    @PostConstruct
    public void start() {
        running = true;
        for (int index = 1; index <= workerConfig.count(); index++) {
            Thread thread = new Thread(this::runWorkerLoop, "mailowWorker-" + index);
            thread.start();
            workerThreads.add(thread);
        }
        log.info("Started {} email worker(s)", workerConfig.count());
    }

    @PreDestroy
    public void stop() {
        running = false;
        // No interrupt: a worker mid-delivery finishes, then sees running == false and exits.
        for (Thread thread : workerThreads) {
            try {
                thread.join(30_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        log.info("Email workers stopped");
    }

    private void runWorkerLoop() {
        while (running) {
            try {
                Optional<Email> claimed = deliveryService.claimNext();
                if (claimed.isPresent()) {
                    deliveryService.deliver(claimed.get());
                } else {
                    deliveryService.recoverAbandonedJobs();
                    sleepQuietly(workerConfig.pollIntervalMs());
                }
            } catch (Exception unexpected) {
                // e.g. database briefly unavailable. Never let a worker thread die.
                log.error("Worker loop error, backing off", unexpected);
                sleepQuietly(workerConfig.pollIntervalMs() * 5);
            }
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            // Interrupt is only sent by stop(); the loop condition ends the thread.
            Thread.currentThread().interrupt();
        }
    }
}
