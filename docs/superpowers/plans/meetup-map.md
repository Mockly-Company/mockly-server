# 동네면접 지도 API 구현 계획

기준: `04f331b` + 미커밋 작업 트리. [지도 검색 명세 16~18과 인수 기준](../../backlog/meetup-map-search-plan.md)을 따른다. 기존 GET의 HTTP 계약과 스키마를 유지한다. demo와 로컬 검증은 배포 증거가 아니다. 모바일 main `efa80f7f`는 목업이며 API 연동 전이다.

## 서버 인수 기준
- AC1: 로그인 필수. 범위 XOR, 좌표, 정수, 선택 ID 검증 실패는 400. DEVICE 성공 요청마다 기록 1건, 응답은 private, no-store.
- AC2: 동일 조건과 시각의 GET 전체 ID와 표시 집합이 같다. 근사점만 사용하고 화면 이동으로 검색 범위를 바꾸지 않는다.
- AC3: N 이하 전부 개별, 초과 시 XYZ 집계. B 초과 시 화면 우선 분할. 중복과 누락 없이 실제 구성점으로 대표한다.
- AC4: 선택 목록은 원래 조건과 최신 노출 조건을 적용한 격자 및 ID 합집합이다. 페이지와 정렬은 기존 GET 기준이다.

## 초기 구현 순서 (이전 계획)
1. domain/meetup 하위 dto/request, repository, service, controller별 실패 테스트를 먼저 작성한다.
2. 입력을 MeetupSearchCriteria로 변환하고 기존 공간 및 차단 조건을 공유한다. 격자 경계와 합집합을 검증한다.
3. 마커 및 선택 목록 POST를 연결하고 controller/docs에서 성공과 오류를 문서화한다.
4. ./gradlew test 및 ./gradlew openapi3 실행 후 두 경로와 필드를 확인한다. 독립 검토에서 발견한 결함은 재현 후 회귀 테스트로 고정한다.

## 현재 결정과 검증 범위

- `MeetupMapService`: N=500, B=1,000, 정수 줌 0~22, 격자 레벨은 줌 + 2다. B는 최종 표시 항목과 선택 요청의 중복 제거 전 ID 합계 한도이지 검색 건수 상한이 아니다.
- PostgreSQL 집계를 유지한다. `MeetupMapRepository.probe`로 최대 501건을 확인하고 500건을 초과하면 `PostgresGridRepository`가 전체 조건에서 요약과 대표점을 계산한다. Java의 `MeetupGridPolicy.allocate`는 화면 우선 분할을 결정한다. 전체 공개점을 Java로 가져와 집계하는 JPA/JDBC 비교는 실험용이다. H2 테스트는 별도로 `points`와 `MeetupGridPolicy.aggregate`를 사용한다.
- `MeetupSearchPlan.apply()`는 PostgreSQL에서만 `SET LOCAL plan_cache_mode = force_custom_plan`을 실행한다. 넓은 검색에서도 현재 파라미터로 계획을 세우도록 GET 목록(건수 조회 포함)과 POST 마커 트랜잭션에 한정한다. 선택 목록 `cluster-search`와 상세에는 적용하지 않는다. 커밋·롤백 뒤 이전 설정으로 돌아가며 전역·풀 설정은 바꾸지 않는다.
- GET 목록과 두 POST는 각각 `REPEATABLE_READ`를 적용한다. GET의 페이지와 COUNT는 한 요청에서 같은 스냅샷을 본다. DEVICE 이용 기록을 쓰므로 읽기 전용으로 전환하지 않는다. 별도 HTTP 요청끼리 스냅샷을 공유하지 않는다.
- 추가 인덱스와 성능 실험은 종료한다. 변경본 회귀 검증은 별도다. `MeetupMapControllerTest`로 요청·응답, `MeetupMapFlowTest`로 노출·선택 결과, 격리된 PostgreSQL에서 `MeetupMapPostgresTest`로 DB 고유 동작을 확인한다. H2 통과만으로 실행 계획이나 연결 재사용 시 설정 복원을 판정하지 않는다.

## 9. 이전 측정 기록: PostgreSQL 실시간 격자 집계

아래는 당시 `04f331b` + 실험용 작업 트리의 비교다. 현재 배포 성능이나 `SET LOCAL` 적용 효과를 나타내지 않는다.
PostgreSQL은 동일 스냅샷에서 최대 501건을 확인하고 500건을 초과하면 전체 조건으로 집계한다.
DB가 공개점별 가중치, 격자 요약, 대표점을 계산한다. Java는 요약으로 화면 우선 분할을 결정한다.
SQL 재귀로 전역 예산을 관리하는 안은 분기 간 우선순위 관리 및 반복 스캔 때문에 채택하지 않았다.
모든 결과가 서로 다른 격자라면 요약 수도 전체 건수까지 증가한다. B는 최종 표시 항목 한도다.

### 당시 재현 방법 (기록용)

로컬 전용 일회성 컨테이너에서만 실행한다. 기존 DB에 연결하지 않는다.

```sh
docker run --rm -d --name mockly-map9-04f331b -p 127.0.0.1:55439:5432 -e POSTGRES_HOST_AUTH_METHOD=trust -e POSTGRES_DB=map9 postgres:16-alpine
MAP9_PG=true ./gradlew test --tests '*MeetupMapPostgresTest' --rerun-tasks
docker stop mockly-map9-04f331b
```

무작위 전용 스키마, Hibernate 테이블과 공개 좌표·시작 시각 인덱스. Flyway 운영 복제본이 아니다.
시작 전 모임 10만 건 중 절반은 같은 좌표, 절반은 분산했다. 줌 12, 단일 사용자, 2회 준비 후 20회.
같은 트랜잭션에서 신규 서비스와 기존 조회+Java 집계를 순서대로 실행했다. 기존 경로는 요청 검증을 제외한다.
HTTP, 응답 직렬화, 목록 COUNT는 p95에서 제외했다. 두 응답은 배열 순서를 무시하고 모든 값을 대조했다.

| 영역 | Java p95 ms | DB 집계 경로 p95 ms | data JSON bytes | 목록 COUNT 단독 ms |
|---|---:|---:|---:|---:|
| 좁은 125건 | 2.67 | 4.05 | 16602 | 0.23 |
| 동일점 5만 건 | 59.44 | 42.49 | 164 | 158.84 |
| 광역 10만 건 | 138.90 | 403.34 | 85653 | 140.18 |

EXPLAIN (ANALYZE, BUFFERS) 단일 실행: 광역 요약 6487건 85.98ms, 최종 1000개 254.82ms.
각 shared hit 2967, temp read/written 122/691 및 624/2243 블록, 디스크 정렬 4016kB.
COUNT는 GET 노출 조건을 재현한 별도 SQL이며 실제 GET 전체 시간은 아니다.
밀집 단일 격자 대표점 쿼리는 queryForObject라 실행 계획 수집에서 제외했다.
반경과 필터 4종, 차단과 신청 예외, 경계 501건 선택을 별도 확인했다.

**당시 판단:** 광역에서 두 번의 집계와 디스크 정렬 비용이 커 배포 판단을 보류했다.
중간 결과 재사용과 요약 전송 상한은 당시 검토 후보였으며 현재의 추가 실험 과제가 아니다. 캐시 및 사전 집계는 도입하지 않았다.
