package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.notification.client.FcmPushClient;
import com.domeet.backend.domain.notification.repository.PushDeliveryRepository;
import com.domeet.backend.domain.notification.repository.UserPushTokenRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PushDeliveryService {
	private static final Logger log = LoggerFactory.getLogger(PushDeliveryService.class);
	private static final int MAX_ATTEMPTS = 5;
	private final PushDeliveryRepository deliveries;
	private final UserPushTokenRepository tokens;
	private final FcmPushClient fcm;
	private final DatabaseClock clock;
	private final TransactionTemplate transactions;
	private final boolean enabled;

	public PushDeliveryService(PushDeliveryRepository deliveries, UserPushTokenRepository tokens,
			FcmPushClient fcm, DatabaseClock clock, PlatformTransactionManager manager,
			@Value("${domeet.notification.fcm-enabled:false}") boolean enabled) {
		this.deliveries = deliveries;
		this.tokens = tokens;
		this.fcm = fcm;
		this.clock = clock;
		this.transactions = new TransactionTemplate(manager);
		this.enabled = enabled;
	}

	@Scheduled(fixedDelayString = "${domeet.notification.fcm-delay-ms:2000}",
			initialDelayString = "${domeet.notification.fcm-initial-delay-ms:5000}",
			scheduler = "pushDeliveryScheduler")
	public void deliverPending() {
		if (!enabled) return;
		for (int index = 0; index < 10 && deliverOne(); index++) {
			// Limit each tick so new notifications do not monopolize the scheduler.
		}
	}

	boolean deliverOne() {
		UUID leaseId = UUID.randomUUID();
		var claim = transactions.execute(status -> {
			var now = clock.statementTime();
			return deliveries.claim(now, now.plusSeconds(180), leaseId).orElse(null);
		});
		if (claim == null) return false;
		var payload = transactions.execute(status ->
				deliveries.findDeliverable(claim.getId(), leaseId, clock.statementTime()).orElse(null));
		if (payload == null || claim.getAttemptCount() > MAX_ATTEMPTS) {
			transactions.executeWithoutResult(status -> deliveries.complete(claim.getId(), leaseId, clock.statementTime()));
			return true;
		}

		var result = fcm.send(payload.getToken(), payload.getNotificationId(), payload.getTitle(), payload.getBody(),
				payload.getRemainingSeconds());
		transactions.executeWithoutResult(status -> {
			var now = clock.statementTime();
			if (result.outcome() == FcmPushClient.Outcome.RETRY && claim.getAttemptCount() < MAX_ATTEMPTS) {
				var delay = Duration.ofSeconds(60L << (claim.getAttemptCount() - 1));
				var providerDelay = result.retryAfter();
				if (providerDelay.compareTo(Duration.ofMinutes(15)) > 0) providerDelay = Duration.ofMinutes(15);
				if (providerDelay.compareTo(delay) > 0) delay = providerDelay;
				var retryAt = now.plus(delay);
				if (retryAt.isBefore(payload.getDeadline())) {
					deliveries.retry(claim.getId(), leaseId, now, retryAt);
					return;
				}
			}
			if (deliveries.complete(claim.getId(), leaseId, now) == 1) {
				if (result.outcome() == FcmPushClient.Outcome.UNREGISTERED) {
					tokens.deactivateUnregistered(payload.getTokenId(), payload.getRegisteredAt());
				} else if (result.outcome() != FcmPushClient.Outcome.SENT) {
					log.warn("FCM delivery {} ended with {}", claim.getId(), result.outcome());
				}
			}
		});
		return true;
	}
}
