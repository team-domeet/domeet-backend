package com.domeet.backend.domain.region.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.region.controller.RegionResponse;
import com.domeet.backend.domain.region.repository.RegionRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.awt.geom.Path2D;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional(readOnly = true)
public class RegionService {
	private static final String ATTRIBUTION = "통계청 SGIS (https://sgis.kostat.go.kr, 공공누리 제1유형) · "
			+ "https://github.com/vuski/admdongkor (CC BY 4.0, https://creativecommons.org/licenses/by/4.0/) · 두밋 가공";
	private final RegionRepository regions;
	private final LoginSessionService sessions;
	private final SignupTokenIssuer signupTokens;

	public RegionService(RegionRepository regions, LoginSessionService sessions, SignupTokenIssuer signupTokens) {
		this.regions = regions;
		this.sessions = sessions;
		this.signupTokens = signupTokens;
	}

	public RegionResponse.Options list(String authorization, String parentCode, String q) {
		sessions.requireActiveMember(authorization);
		if ((parentCode != null && (parentCode.isBlank() || parentCode.length() > 20))
				|| (q != null && (q.isBlank() || q.length() > 100 || q.indexOf(0) >= 0))) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		if (parentCode != null && !regions.existsActiveBoundary(parentCode)) {
			throw new CustomException(ErrorCode.REGION_NOT_FOUND);
		}
		var rows = regions.findMapRegions(parentCode == null ? "" : parentCode, q == null ? "" : q.strip());
		return new RegionResponse.Options(rows.stream().map(this::item).toList());
	}

	private RegionResponse.Item item(RegionRepository.MapRow row) {
		return new RegionResponse.Item(row.getCode(), row.getName(), row.getFullName(), row.getParentCode(),
				row.getLevel(), row.getLongitude(), row.getLatitude(), row.getVersion());
	}

	public RegionResponse.Feature boundary(String authorization, String code) {
		sessions.requireActiveMember(authorization);
		var boundary = regions.findBoundary(code).orElseThrow(() -> new CustomException(ErrorCode.REGION_NOT_FOUND));
		return new RegionResponse.Feature("Feature", code, new RegionResponse.Properties(code, boundary.getVersion(), ATTRIBUTION),
				JsonMapper.shared().readTree(boundary.getGeometry()));
	}

	public RegionResponse.Item resolve(String authorization, double longitude, double latitude) {
		sessions.requireActiveMember(authorization);
		return resolvePoint(longitude, latitude);
	}

	// 가입 중인 사용자는 회원 세션이 없으므로 가입 토큰으로 확인한다. 좌표는 저장하지 않는다.
	public RegionResponse.Item resolveForSignup(String authorization, double longitude, double latitude) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN);
		}
		try {
			signupTokens.verify(authorization.substring(7));
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN, exception);
		}
		return resolvePoint(longitude, latitude);
	}

	private RegionResponse.Item resolvePoint(double longitude, double latitude) {
		for (var candidate : regions.findPointCandidates(longitude, latitude)) {
			var geometry = JsonMapper.shared().readTree(candidate.getGeometry());
			var polygons = geometry.path("coordinates");
			if ("Polygon".equals(geometry.path("type").asString())) {
				polygons = JsonMapper.shared().createArrayNode().add(polygons);
			}
			for (var polygon : polygons) {
				if (contains(polygon, longitude, latitude)) {
					return item(candidate);
				}
			}
		}
		throw new CustomException(ErrorCode.REGION_NOT_FOUND);
	}

	// GeoJSON의 첫 링은 외곽선이고 나머지는 구멍이다. 짝홀 규칙으로 내부의 호수·다른 지역을 제외한다.
	private boolean contains(JsonNode polygon, double longitude, double latitude) {
		var path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
		for (var ring : polygon) {
			var start = ring.get(0);
			path.moveTo(start.get(0).asDouble(), start.get(1).asDouble());
			for (int i = 1; i < ring.size(); i++) {
				var vertex = ring.get(i);
				path.lineTo(vertex.get(0).asDouble(), vertex.get(1).asDouble());
			}
			path.closePath();
		}
		return path.contains(longitude, latitude);
	}
}
