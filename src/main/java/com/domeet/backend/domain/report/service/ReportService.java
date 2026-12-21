package com.domeet.backend.domain.report.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.user.service.ProfilePhotoStorage;
import com.domeet.backend.domain.group.service.GroupPhotoStorage;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {
	private final ReportRepository reports;
	private final LoginSessionService sessions;
	private final ProfilePhotoStorage photos;
	private final GroupPhotoStorage groupPhotos;
	private final DatabaseClock clock;

	public ReportService(ReportRepository reports, LoginSessionService sessions, ProfilePhotoStorage photos, GroupPhotoStorage groupPhotos,
			DatabaseClock clock) {
		this.reports = reports;
		this.sessions = sessions;
		this.photos = photos;
		this.groupPhotos = groupPhotos;
		this.clock = clock;
	}

	@Transactional
	public long submitProfileReport(String authorization, ProfileTarget target, long targetId, String reason,
			String description) {
		long reporter = sessions.requireActiveMember(authorization);
		Instant at = clock.statementTime();
		var snapshot = switch (target) {
			case USER -> reports.findUserSnapshot(targetId);
			case GROUP -> reports.findGroupSnapshot(targetId);
		};
		var profile = snapshot.orElseThrow(() -> new CustomException(ErrorCode.REPORT_TARGET_NOT_FOUND));
		long reportId = insertReport(reporter, target.name(), targetId, reason, description, at);
		long evidenceId = reports.insertProfileEvidence(reportId, target.name() + "_PROFILE", profile.getSnapshot(), at);
		if (profile.getImageKey() != null) {
			reports.insertProfileEvidencePhoto(evidenceId, target == ProfileTarget.GROUP
					? groupPhotos.copyForReport(profile.getImageKey()) : photos.copyForReport(profile.getImageKey()));
		}
		return reportId;
	}

	@Transactional(readOnly = true)
	public String readOwnStatus(String authorization, long reportId) {
		long userId = sessions.requireActiveMember(authorization);
		return reports.findReporterStatus(reportId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_NOT_FOUND));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public long submitMessageReport(long userId, long roomId, long messageId, Instant joinedAt, Instant sentAt,
			String reason, String description, Instant at) {
		long id = insertReport(userId, "MESSAGE", messageId, reason, description, at);
		reports.captureMessageEvidence(id, roomId, messageId, joinedAt, sentAt, at);
		return id;
	}

	private long insertReport(long userId, String targetType, long targetId, String reason, String description, Instant at) {
		return reports.insertReport(userId, targetType, targetId, reason, description, at)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_ALREADY_RECEIVED));
	}

	public enum ProfileTarget { USER, GROUP }
}
