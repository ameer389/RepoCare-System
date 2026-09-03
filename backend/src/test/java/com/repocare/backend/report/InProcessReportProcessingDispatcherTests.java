package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class InProcessReportProcessingDispatcherTests {

    @Test
    void dispatchRunsJobThroughDedicatedMedicalReportExecutor() throws Exception {
        ThreadPoolTaskExecutor executor = new MedicalReportAsyncConfig().medicalReportTaskExecutor(
                new MedicalReportAsyncProperties(1, 1, 1, Duration.ofMinutes(30), Duration.ofSeconds(5)));
        InProcessReportProcessingDispatcher dispatcher = new InProcessReportProcessingDispatcher(executor);
        CountDownLatch ran = new CountDownLatch(1);
        String[] threadName = new String[1];

        dispatcher.dispatch("rep-1", 1, () -> {
            threadName[0] = Thread.currentThread().getName();
            ran.countDown();
        });

        assertThat(ran.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(threadName[0]).startsWith("medical-report-");
        executor.shutdown();
    }

    @Test
    void saturatedBoundedExecutorRejectsWork() throws Exception {
        ThreadPoolTaskExecutor executor = new MedicalReportAsyncConfig().medicalReportTaskExecutor(
                new MedicalReportAsyncProperties(1, 1, 0, Duration.ofMinutes(30), Duration.ofSeconds(1)));
        InProcessReportProcessingDispatcher dispatcher = new InProcessReportProcessingDispatcher(executor);
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        dispatcher.dispatch("rep-1", 1, () -> {
            firstStarted.countDown();
            try {
                releaseFirst.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(firstStarted.await(2, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> dispatcher.dispatch("rep-2", 1, () -> { }))
                .isInstanceOf(TaskRejectedException.class);

        releaseFirst.countDown();
        executor.shutdown();
    }
}
