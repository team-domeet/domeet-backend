package com.domeet.backend.global.config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.annotation.Scheduled;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulingConfigTests {
	@Test
	void runsDefaultScheduledWorkWhilePushDeliveryIsBlocked() throws InterruptedException {
		var tasks = new ScheduledTasks();
		try (var context = new AnnotationConfigApplicationContext()) {
			context.register(SchedulingConfig.class, TaskSchedulingAutoConfiguration.class);
			context.registerBean(ScheduledTasks.class, () -> tasks);
			context.refresh();
			try {
				assertTrue(tasks.pushStarted.await(5, TimeUnit.SECONDS));
				assertTrue(tasks.defaultRanDuringPush.await(5, TimeUnit.SECONDS));
			} finally {
				tasks.releasePush.countDown();
			}
		}
	}

	static class ScheduledTasks {
		private final CountDownLatch pushStarted = new CountDownLatch(1);
		private final CountDownLatch defaultRanDuringPush = new CountDownLatch(1);
		private final CountDownLatch releasePush = new CountDownLatch(1);

		@Scheduled(initialDelay = 0, scheduler = "pushDeliveryScheduler")
		void push() throws InterruptedException {
			pushStarted.countDown();
			releasePush.await();
		}

		@Scheduled(fixedDelay = 10)
		void defaultWork() {
			if (pushStarted.getCount() == 0 && releasePush.getCount() == 1) {
				defaultRanDuringPush.countDown();
			}
		}
	}
}
