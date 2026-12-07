# GROUP-008 그룹 자동 해체 계획

## Goal

마지막 활성 멤버가 GROUP-007 탈퇴 API를 호출할 때 멤버십과 그룹 해체를 원자 처리하고, 외부 그룹 효과를 명시적 계약으로 연결한다.

## Architecture

GroupDepartureService가 기존 사용자 → 그룹 → 멤버십 잠금 순서를 유지하고 활성 인원을 재검증한다. 비마지막 탈퇴는 GroupDepartureEffects를 사용한다. 마지막 탈퇴는 GroupDisbandmentEffects의 투표 종료, 탐색 제외, 신고 증거 보존 채팅 삭제, 조건부 공식 채팅 종료 작업을 같은 트랜잭션에서 호출한 뒤 Group의 상태·시각과 멤버 이력을 바꾼다.

## Tech Stack

Java 21, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, PostgreSQL, JUnit 5. 기존 V7 스키마를 재사용하며 새 마이그레이션이나 의존성은 추가하지 않는다.

## Spec

[GROUP-008 설계](../specs/2026-12-07-group-disband-design.md), 이슈 #43, Notion 기능·기술·UI 명세 참조.

## Global Constraints

- 새 API 경로와 수동 해체 동작을 만들지 않는다.
- 채팅·매칭·탐색·신고 저장소 테이블은 직접 수정하지 않는다.
- 실제 외부 어댑터가 없다면 기본 프로필은 fail-closed 한다. group-mock은 호출만 로그로 남긴다.
- 기존 그룹장 위임, 활성 소속·정원·리더 수 규칙과 사용자 → 그룹 잠금 순서를 보존한다.
- 그룹 해체 후 그룹 및 멤버 이력은 보존하며 해체 그룹 복구 정책은 추가하지 않는다.
- 개인 이름, 주석, 새 의존성, 새 마이그레이션은 추가하지 않는다.

## Review Focus

마지막 인원 경계, 그룹장 직접 탈퇴 경계, 동일 멤버 중복 요청, port 실패 롤백, 채팅 증거 보존 adapter 계약, 해체 후 조회·초대 차단.

## Implementation Order

1. PostgreSQL 통합 테스트를 먼저 추가해 마지막 멤버 상태 전이와 실패·경합을 확인한다.
2. 기존 엔티티 메서드와 GROUP-008 effects port 및 프로필 adapter를 최소 변경으로 구현한다.
3. GROUP-007 OpenAPI 제안 계약, 스키마/연동 문서와 설계를 맞춘다.
4. 전체 PostgreSQL 빌드, YAML 파싱, diff 검증 후 리뷰·커밋·PR을 만든다.
