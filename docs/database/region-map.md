# DISCOVER-002 전국 행정구역과 지도 (#260)

기존 regions.code를 키로 유지한다. V49는 1:1 region_boundaries(code FK/PK, 내부 대표점, WGS84 경계, 검색용 사각형, 자료 버전)를 추가한다. V50에서 시도 2자리, 시군구 5자리, 행정 읍면동 10자리 문자열을 상위부터 등록한다. region_adjacencies는 V47의 정렬된 코드 쌍으로 유지한다. 기존 FK·필터·기존 코드의 활성 여부는 변경하지 않는다. 가입 및 필터 옵션의 기존 전체 계층 계약을 유지한다.

기준 자료는 SGIS의 행정동 경계를 가공한 [vuski/admdongkor ver20261001](https://raw.githubusercontent.com/vuski/admdongkor/3bc00489b76696db864bdbea4b19985cdfa8b403/ver20261001/HangJeongDong_ver20261001.geojson). 원본 SHA-256 대조 후 상위 구역을 합치고 직접 맞닿은 경계선을 계산한다. 점 접촉과 중첩 면적은 인접으로 추정하지 않는다. 새 버전은 별도 마이그레이션으로 처리한다.

## 자료와 출처 표기

본 데이터는 통계청 통계지리정보서비스(SGIS, https://sgis.kostat.go.kr)에서 공공누리 제1유형으로 개방한 행정동 경계를 가공한 것이며(가공: [vuski/admdongkor](https://github.com/vuski/admdongkor)), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)으로 배포된다. 두밋은 행정코드 계층화, 상위 경계 병합·단순화, 내부 대표점 및 인접 관계를 추가했다. 원문은 [LICENSE-DATA](../../src/main/resources/regions/LICENSE-DATA.txt). 저장소의 코드와 경계 데이터의 라이선스는 별도로 관리한다. 모바일 지도에도 출처 표기를 유지한다.

- [고정 원본](https://raw.githubusercontent.com/vuski/admdongkor/3bc00489b76696db864bdbea4b19985cdfa8b403/ver20261001/HangJeongDong_ver20261001.geojson) SHA-256 `843ece3a0b3429742cd4a1b699cc13987a88b5e5401f382e7fdaaa194ea5e605`.
- V50 리소스 `20261001.tsv.gz` SHA-256 `1e9bbb75bd76e05cb86e57f3ed3bc791a524edc6dcc350d6ff891d1f428075ef`. 외부 서비스 호출 없이 앱에 포함된 압축본으로 적재한다.
- 2026-10-01 스냅샷 기준 16개 시도, 256개 시군구, 3,559개 행정 읍면동. 행정동을 법정동으로 변환하지 않는다. 원본의 시도와 시군구 코드, adm_cd2를 사용하고 선행 0을 보존한다. 특례시의 일반구도 자료가 제공하는 시군구 단위를 그대로 쓴다.
- 원본을 행정기관 고시의 실시간 사본으로 간주하지 않는다. 신규·분리·통합 코드는 출시 시점 행정안전부 행정기관 코드와 재대조한다. 원본과 법적 경계가 다를 수 있으므로 행정 처리나 위치 인증에 쓰지 않는다.

## 생성과 검증

빌드 및 서비스에는 Python, 외부 지도 서버, PostGIS가 필요 없다. 데이터 담당자가 원본을 교체하거나 재현할 때만 Python 3.14, Shapely 2.2.0(GEOS 3.14.1)을 사용한다. 재현은 별도 체크아웃에서 진행한다.

```powershell
python -m venv .venv-regions
.\.venv-regions\Scripts\python.exe -m pip install "shapely==2.2.0"
curl.exe -fLsS (Get-Content tools/regions/source-url.txt -Raw).Trim() -o "$env:TEMP/regions.geojson"
.\.venv-regions\Scripts\python.exe -X utf8 tools/regions/build_snapshot.py "$env:TEMP/regions.geojson"
```

- 원본 경도·위도(WGS84)를 유지한다. 면 내부가 겹치지 않고 접한 선 길이가 양수인 경우만 인접으로 저장한다. 원본의 점 접촉, 경계 공백, 겹친 면, 바다 건너 거리로 이웃을 만들지 않는다. 정렬된 쌍 9,795개, 직접 이웃이 없는 54개는 선택 지역만 조회한다. 자료 자체가 없는 기존 동은 기존 503 동작 유지.
- 전국 3,831건 유효성·대표점 포함 확인. 시도/시군구는 지도 표시 전용으로 단순화해 경계 사이에 미세한 오차가 있을 수 있다. 읍면동 원형으로 좌표를 판정한다. 면적 중심이 영역 밖으로 나가는 경우를 피하려고 실제 영역 안에 있는 대표점을 사용한다.
- 지도 목록은 별도 경계가 연결된 지역만 조회하며, 전국 전체 경계를 한 번에 전송하지 않는다. PostgreSQL box GiST로 후보를 추린 뒤 다각형의 내부 구멍과 섬을 구분한다. 후보가 여러 개면 코드순 첫 포함 지역을 반환한다. 해상·정확한 경계선은 결과가 없을 수 있다.
- 기존에 관리자가 비활성화한 코드를 자동 활성화하지 않는다. 같은 코드의 단계가 다르면 트랜잭션을 중단한다. 다른 코드에 대한 참조는 원래대로 유지한다. 테스트나 개발용 fixture는 src/test 또는 docs/integration에서만 생성한다. 기존 DB에 임의 코드가 있다면 자동으로 실제 지역에 매칭하지 않는다. 기존 호환 API는 활성 레거시 코드를 포함할 수 있다.
- 기존 스냅샷을 덮어쓰지 않는다. 변경 시 새 버전 리소스와 Flyway를 추가한다. 코드 승계표와 참조 수를 점검한 다음 분할 지역은 수동 재선택하고, 폐지 코드는 승인 후 비활성화한다. 경계와 정렬된 인접 쌍은 같은 배포 트랜잭션에서 갱신한다.
