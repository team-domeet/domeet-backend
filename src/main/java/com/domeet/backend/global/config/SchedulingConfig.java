package com.domeet.backend.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
public class SchedulingConfig {
	@Bean(defaultCandidate = false)
	ThreadPoolTaskScheduler appleRevocationScheduler() {
		var scheduler = new ThreadPoolTaskScheduler();
		scheduler.setThreadNamePrefix("apple-revocation-");
		return scheduler;
	}

	@Bean(defaultCandidate = false)
	ThreadPoolTaskScheduler pushDeliveryScheduler() {
		var scheduler = new ThreadPoolTaskScheduler();
		scheduler.setThreadNamePrefix("push-delivery-");
		return scheduler;
	}
}
