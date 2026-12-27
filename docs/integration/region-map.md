# DISCOVER-002 모바일 통합 가이드

목록 보기와 지도 보기는 동일한 행정구역 코드 집합을 사용한다. API 입력은 Bearer 회원 세션과 문자열 코드다. [OpenAPI](../openapi/regions.yaml) · [데이터](../database/region-map.md)

## 목록·검색

| 선택 | 요청 | 결과 예 |
|---|---|---|
| 시도 | GET /api/v1/regions | 서울특별시 11 |
| 시군구 | GET /api/v1/regions?parentCode=11 | 마포구 11440 |
| 읍면동 | GET /api/v1/regions?parentCode=11440 | 서교동 1144066000 |
| 전국 지역명 검색 | GET /api/v1/regions?q=서교동 | 상위 지역 포함 명칭 |
| 하위 범위 검색 | GET /api/v1/regions?parentCode=11440&q=서교 | 마포구 직속 하위 결과만 |

응답 예시(좌표를 줄여 표기)
```json
{"regions":[{"code":"1144066000","parentCode":"11440","name":"서교동","fullName":"서울특별시 마포구 서교동","level":"EUPMYEONDONG","longitude":126.92379,"latitude":37.55491,"version":"2026-10-01"}]}
```

- 정렬은 코드순이다. 기존 탐색 옵션은 전체 계층과 관심사 목록을 유지한다. 검색은 q와 parentCode 변경 시 이전 요청을 취소하고 결과에 FlatList를 적용한다. 기존 discovery-filter-modal의 앞 80개 고정 절단을 제거한다.
- 전체는 빈 배열이다. 화면에서 상위 지역을 선택하면 이미 선택한 하위를 제거한다. 부모 선택 중 하위를 다시 추가하지 않는다. 하단 목록·상단 칩·지도는 같은 임시 Set을 읽는다. 닫기는 폐기, 초기화는 초안만 변경, 적용 시에만 저장한다.
- 지역 초기화는 성별·나이·관심사를 유지한다. 모든 조건 초기화는 아래 기본값을 적용한다. 재시작 시 GET /api/v1/users/me/discover-filter로 복구한다.

```http
PUT /api/v1/users/me/discover-filter
Content-Type: application/json

{"gender":"ALL","minAge":null,"maxAge":null,"regionCodes":[],"interestIds":[]}
```

저장 후 정규화한 응답을 기준으로 홈을 새로 요청한다. 예시
```http
GET /api/v1/groups?regionCode=11440&regionCode=5011033000&gender=MALE&minAge=23&maxAge=26&interestId=31001
```

위 관심사 ID는 통합 테스트 전용이다. 실제 앱은 /api/v1/users/me/discover-filter-options에서 받은 활성 ID를 사용한다. 전국 통합검색(name)에서는 지역을 제외하므로 지역 적용 시 검색어를 비우거나 전국 검색임을 안내한다. 단일 읍면동의 이웃은 서버가 추가한다. 모바일에서 인접 코드를 함께 보내면 다중 선택이 되어 선택 동 우선순위가 사라진다. 필터를 변경하면 페이지 커서를 버린다.

## 지도

1. 기본 카메라는 목록의 longitude, latitude(영역 내 대표점)를 사용한다. 필요한 행정 단위만 GET /api/v1/regions/11440/boundary로 요청한다. 최초 실행 때 전국 동 경계를 내려받지 않는다. 화면 밖 요청을 취소하고 같은 code와 version 요청은 합친다. 응답은 private, max-age=86400이다. 버전 변경 시 무효화한다.
2. GeoJSON Feature.id는 지역 코드다. geometry.coordinates는 [경도, 위도]다. Polygon은 첫 링이 외곽, 나머지가 내부 제외 영역이다. MultiPolygon은 모든 섬을 그린다. 선택 영역에만 반투명 코랄과 강조선을 적용한다. properties.attribution을 지도 하단에 표시한다.
3. 탭한 Feature.id로 행정 단위를 선택한다. 지도 빈 곳의 좌표 또는 사용자가 요청한 현재 위치는 POST /api/v1/regions/resolve 로 확인한다. 아래 예시는 서교동이다.
```json
{"longitude":126.92379,"latitude":37.55491}
```
4. 반환형은 목록 항목 한 개다. parentCode로 상위 경로를 열고 적용 전에는 임시 선택만 바꾼다. 지도·목록에 GPS를 강제하지 않는다. 현재 위치 버튼을 누를 때만 기기 권한을 요청한다. 분석 로그·URL·영구 저장소에 원좌표를 남기지 않는다.
5. 400은 입력 재확인, 401은 세션 갱신 후 재시도, 403은 이용 제한, 404 REGION_NOT_FOUND는 미지원 위치 또는 비활성 경계다. 바다·경계선·실내 GPS 오차는 목록으로 전환한다. 단일 동 목록 503은 저장 조건을 유지하고 재시도를 제공한다.

## 모바일 남은 작업 (#241)

- 카탈로그 조회, 지도 탭·목록 전환과 초기화·적용 수 동기화, 지도 터치 또는 상단 칩으로 선택 해제, 위치 권한 거절 및 오프라인 재시도 구현.
- 기본 지도 타일은 별도다. 기존 앱이 사용 중인 제공자와 라이선스가 있다면 먼저 재사용한다. 단순 경계 선택만 필요하면 배경 지도 없이 GeoJSON으로 구현 가능하다. 배경 도로와 장소 라벨이 필요하면 Naver Maps 또는 Kakao Maps의 SDK, Expo 네이티브 빌드 호환성, 키·쿼터 및 상업 약관을 승인 후 결정한다. 외부 역지오코딩은 로컬 코드와 일치 여부를 따로 검증해야 하므로 기본 경로에서 제외한다.
- 서울 마포구 서교동·합정동, 제주 우도면, 중복 선택, 단일 동 우선·다중 동 비확장, 빈 목록, 대형 글꼴, 접근성, iOS·Android 권한 거절을 실기기에서 확인한다.
