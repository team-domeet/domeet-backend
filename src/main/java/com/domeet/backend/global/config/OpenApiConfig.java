package com.domeet.backend.global.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(title = "두밋 API", version = "v1",
		description = "현재 구현된 API입니다. 예정 계약은 docs/openapi의 초안을 확인하세요."))
@SecurityScheme(name = "signupBearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
		description = "소셜 로그인 응답의 signupToken을 입력합니다. 로그인 세션용 토큰과 구분합니다.")
@SecurityScheme(name = "accessBearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
		description = "로그인 또는 토큰 갱신 응답의 accessToken을 입력합니다.")
public class OpenApiConfig {

	@Bean
	OpenApiCustomizer nullableMatchVoteChoice() {
		return openApi -> {
			Schema<?> schema = (Schema<?>) openApi.getComponents().getSchemas().get("MatchVoteStatusResponse")
					.getProperties().get("myChoice");
			schema.addEnumItemObject(null);
		};
	}
}
