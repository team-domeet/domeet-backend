# GROUP-007 그룹 탈퇴 및 그룹장 위임 계획

## Goal

일반 멤버의 그룹 탈퇴와 24시간 유효한 그룹장 위임 수락·거절 상태 전이를 PostgreSQL 기반으로 구현한다.

## Architecture

단일 GroupController 아래 GroupDepartureService와 전용 departure/delegation API를 둔다. 위임은 새 엔티티·저장소·마이그레이션으로 보관한다. 그룹·멤버십 상태는 기존 도메인 엔티티에 명시적 전이 메서드로 반영한다. 채팅 접근과 투표 자격 갱신은 별도 port로 두고 mock/Unavailable adapter를 제공한다.

## Tech Stack

Java 21, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, PostgreSQL, Flyway, JUnit 5.

## Spec

[GROUP-007 설계](../specs/2026-12-07-group-leave-design.md), 이슈 #41, Notion 기능/기술/UI 명세 참조.

## Global Constraints

- Java 21 및 기존 Spring 의존성을 유지한다.
- 새 마이그레이션 V9를 추가하며 적용된 DDL을 수정하지 않는다.
- 인증 세션에서 사용자 ID를 얻고 본인 멤버십만 변경한다.
- 잠금 순서는 사용자 ID 오름차순 → 그룹 → 위임이다.
- API 계약은 Notion에 없으므로 신규 제안 계약임을 OpenAPI와 PR에서 표시한다.
- 채팅/매칭 테이블 및 다른 도메인 소유 코드는 수정하지 않는다.
- 주석은 필요한 경우만 추가한다.

## Review Focus

리더십/탈퇴 원자성, 24시간 만료 경계, 동일 대상 권한, 동시 수락·탈퇴, adapter 실패 롤백, API 상태/오류 계약, PostgreSQL 제약.

## 구현 순서

1. 스키마 및 기존 그룹 상태 전이와 테스트 기반시설 확인.
2. PostgreSQL 통합 테스트를 먼저 작성하고 실패를 확인한다.
3. Flyway·엔티티·잠금 저장소·서비스 포트·API 계약을 최소 단위로 구현한다.
4. 테스트를 통과시키고 동시성·롤백 경계를 추가 검증한다.
5. OpenAPI와 연동 가이드를 동기화하고 전체 빌드 및 diff 검증 후 커밋·PR을 만든다.
