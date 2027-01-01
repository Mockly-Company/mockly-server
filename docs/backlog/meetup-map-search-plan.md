# 동네면접 지도 검색 작업 계획

기준: 서버 `04f331b` + 현재 미커밋 구현. **demo는 동작 예시이며 배포 확인이 아니다.** 아래 서버 계약과 앱 연동 목표를 구분한다.
목표는 사용자가 목록을 끝까지 내리기 전에도 검색 범위 전체의 모임을 지도에서 찾는 것이다.

## 1. 현재 구현과 이전 자료

- 서버 경로는 `/api/local-interview-meetups`다. 이전 자료의 `/meetups`, `/api/meetups`는 이 API의 별칭이 아니다. 필드 기준은 해당 버전의 REST Docs/OpenAPI다.
- `GET /api/local-interview-meetups`는 반경 또는 영역을 평면 쿼리 파라미터로 받는다. 필터도 각각 전달한다. 반경의 `centerType` 기본값은 `DEVICE`다. 페이지는 1부터 기본 20건이다. 상세는 같은 경로 뒤에 `/{meetupId}`를 붙인다.
- `addressLabel`에는 단일 지역명(예: 연남동, 상계10동, 종로1가)만 입력한다. 상세 주소는 `fullAddress`에 입력한다. 서버는 생성 시 형식 오류를 400으로 거절하고 기존 값이 형식에 맞지 않으면 `지역 비공개`로 표시한다. 형식 검사는 실재 지명 확인을 대신하지 않는다.
- 목록과 COUNT는 한 요청 안에서 같은 DB 스냅샷을 사용한다. 별도 마커 요청과 스냅샷을 공유하지 않는다. 반경은 공개 좌표 거리(m)를 반올림한 값으로 판정한다. 후보 사각형은 최종 거리 조건보다 좁아지지 않게 잡는다.
- 서버는 모임별 근사 좌표로 검색하고 거리를 계산한다. 영역 검색은 거리 값이 null이고 거리순 요청은 400이다. 기기 위치로 반경 검색하면 위치 이용 기록을 남긴다.
- 모바일 `main` (`efa80f7f`)은 목업으로 서버 연동 전이다. `dev` (`041ad03`)의 목록 페이지 기반 핀과 `placeName` 요구는 이전 조사 기록이다. 서버 목록은 `addressLabel`을 제공한다. 아래 앱 동작은 연동 기준이지 main의 구현 현황이 아니다.
- [와이어프레임](../wireframes/meetup-map.html)의 `publicLocation`, `approvedMemberCount`, `maxMembers`, `status`, `targetExperienceLevels`는 화면 예시다. 실제 핀은 평면 좌표와 참여 인원·정원만 ID와 함께 제공한다. 별도 사용자 위치가 아닌 반경 중심이 거리 원점이다. 장소 필터와 지역·역 자동완성은 두 POST의 기능이 아니다.
- [프론트 안내](../frontend/epic-10-local-interview-meetups.md)와 [기존 정책 메모](meetup-policy-alignment.md)가 다르면 아래 결정 사항을 먼저 확인한다.

## 2. 지도 검색 정책 (01~12)

- 기존 목록과 상세 GET을 유지한다. 신규 마커와 선택 목록은 별도 POST로 조회한다. 경력은 기존 4등급 중 하나다. [이전 정책 메모](meetup-policy-alignment.md)의 공개 상세 초안과 구분한다.
- 동일 상태에서 목록 전체와 지도 구성 모임의 ID 집합이 같아야 한다. 취소 등 두 조회 사이의 변경만 허용한다. 예: 목록 25건 조회 후 한 건이 취소되면 지도는 24건이다. 헤더는 목록 건수를 사용하고 차이만으로 재시도하지 않는다. 건수가 같아도 ID가 다르면 같은 상태에서는 결함이다.
- 주기적 자동 갱신은 없다. 재검색, 수동 새로고침, 필터 및 본인의 관련 상태 변경 시 갱신한다. 상세 진입 시 최신 상태를 확인한다. 접근할 수 없으면 사유를 노출하지 않고 관련 결과를 갱신한다. 참여 처리 시 정원과 권한을 다시 검증한다.
- PostgreSQL에서 공개 근사좌표로 검색한 뒤 실시간 집계한다. 격자 캐시와 사전 집계는 보류한다. 마감·정원 충족만으로 제외하지 않으며 시작 정각부터 제외한다.
- 사용자가 묶음을 누르면 확대하지 않고 기존 하단 목록을 교체한다. 개별 핀은 상세로 연결한다. 복귀 시 검색 조건·정렬·지도와 스크롤 상태를 복원한다.
- 앱은 같은 응답 안에서 터치 영역이 겹치는 핀과 묶음만 재병합한다. 원본 ID를 보존하며 개별 핀은 1개, 묶음은 모임 수로 합산한다. 12개와 8개 묶음에 핀 하나를 더하면 21개다. 확대·축소 시 원본부터 다시 계산한다.
- 격자 ID는 과거 명단이 아니라 Web Mercator XYZ 영역을 식별한다. 서버는 고정 원점과 반개구간 경계를 사용해 한 점을 한 격자에만 배정한다. 마지막 검색 범위는 ‘이 지역 검색’ 시에만 현재 화면으로 교체한다.
- PostgreSQL은 최대 501건을 먼저 조회한다. 500건(N) 이하면 전부 개별 핀, 초과하면 원래 검색 전체를 `zoomLevel + 2` 격자로 집계한다. 501건으로 결과를 자르지 않는다.

## 13~15. 표시 정책과 구현 검증

| 항목 | 설계 기준 | 비교한 대안과 이유 |
| --- | --- | --- |
| 13. 반환 예산 | 항목 예산 B ≥ N. 초과 시 화면 안부터 세분화하고 밖은 상위 격자로 유지 | 무제한 반환은 분산 지역에 취약하고 전역 단일 레벨은 확대 시 대표점이 화면 밖으로 밀릴 수 있다. |
| 14. 재조회 | 조작 종료 후 아래 응답 조건으로 판단 | 매 이동 요청은 중복되고 앱만으로는 서버 묶음을 분해할 수 없다. |
| 15. 대표점 | 공개점 평균에 가장 가까운 구성 공개점. 동률은 ID 순 | 격자 중심은 검색 경계 밖, 평균 자체는 모임이 없는 곳일 수 있다. |

B=1,000은 핀 수와 묶음 수의 합에 적용한다. 상위 격자를 나눌 때 비어 있지 않은 자식 전체가 예산에 들어가야 부모를 교체한다. 화면 안에 구성원이 있는 칸부터 얕은 레벨, XYZ 순으로 처리한다. 평균에는 같은 좌표의 모임도 각각 포함한다. 예산 때문에 상위 묶음이 남는 화면 우선 집계에서만 화면 안에 구성원이 있으면 그 공개점들로 대표 후보를 제한한다. 일반 집계는 이동만으로 대표점을 바꾸지 않는다.

## 16. 마커 조회 API

기존 GET 목록·상세는 유지한다. 두 POST 모두 로그인 필수이며 `Authorization: Bearer {accessToken}`, `Content-Type: application/json`을 사용한다. 성공 응답은 HTTP 200, ApiResponse(success, data, error, message, timestamp)로 감싼다. 응답 예시는 data만 표시한다.

### 공통 입력과 노출 조건

- searchCondition은 필수다. radius 또는 bounds 중 한 객체만 보낸다. 사용하지 않는 객체는 생략한다. radius는 latitude·longitude·centerType 필수, radiusMeters는 1~50,000 정수, 생략 시 3,000이다. DEVICE는 기기 위치, REGION은 선택한 지역·역이다. 기기 위치가 없을 때 임의의 기본 좌표를 DEVICE로 보내지 않는다.
- bounds와 viewportBounds는 swLat, swLng, neLat, neLng 네 숫자가 필수다. 위도 −90~90, 경도 −180~180, 남서 좌표는 북동 좌표 이하다. XYZ 변환 시 극지방은 투영 가능 범위로 제한하고, 검색 필터 자체는 기존 목록과 일치시킨다.
- filters는 선택이다. 미선택 필드는 생략한다. jobCategory(DEVELOPER, DESIGNER, PRODUCT_MANAGER), jobRole(BACKEND, FRONTEND, AI_ML, DATA_ENGINEERING), interviewType(TECHNICAL, CULTURE_FIT, PORTFOLIO), experienceLevel(ENTRY, JUNIOR, MID, SENIOR). 현행 GET과 동일하게 항목별 단일 값, 항목 간 AND다. 새 검색 시 두 API에 같은 필터를 보낸다.
- 와이어프레임의 `DATA_AI`, `BEHAVIORAL`, `MIXED`는 지원하지 않는다. 경력은 3구간 복수 선택이 아니라 4등급 단일 선택이다. 전체는 필드를 생략한다. 예시 값을 임의로 치환하지 않는다.
- 원래 검색 범위와 현재 화면은 독립적이다. 반경·영역 검색 모두 근사좌표만 사용한다. 서버의 공통 차단·신청 예외, 시작·취소·숨김 조건은 두 API에 동일하게 적용한다.

### POST /api/local-interview-meetups/markers

> **16-1 결정: 마커 조회는 POST JSON Body로 확정.** GET과 비교해 기기 좌표가 URL에 남는 경로를 줄이고 검색 범위와 현재 화면을 분리하기 쉽다. 조회 전용이며 기존 목록 GET은 유지한다. 본문과 오류 로그에도 좌표를 남기지 않는다.

- 10km는 demo 예시다. 10km 검색 시 GET과 POST에 `radiusMeters=10000`을 명시한다. 서버 기본값은 3,000m다.
- 줌 레벨과 현재 화면 네 좌표는 항상 전달한다. 지도만 이동하면 마지막 검색 범위를 유지한다. 직군·직무·면접 유형·경력 필터는 선택이며 정렬·page·size는 제외한다.

> **16-2 결정: C안(객체 분리) 확정.** 마커와 클러스터 목록에서 searchCondition.radius 또는 searchCondition.bounds 중 하나만 보낸다. 필드 조합으로 유형을 추론하거나 별도 searchType을 중복 전송하지 않는다. 둘 다 포함하거나 모두 생략하면 400이다.

**반경 검색 요청 예시**: radius.centerType은 필수다. 내 위치는 DEVICE, 검색한 지역·역은 REGION이다. 선택 필터는 최상위 filters에 둔다.

```json
{
  "searchCondition": {
    "radius": {
      "latitude": 37.5551,
      "longitude": 126.9227,
      "radiusMeters": 10000,
      "centerType": "REGION"
    }
  },
  "zoomLevel": 14,
  "viewportBounds": {
    "swLat": 37.54,
    "swLng": 126.9,
    "neLat": 37.57,
    "neLng": 126.95
  }
}
```

**영역 검색 후 지도를 이동한 요청 예시**: 마지막으로 ‘이 지역 검색’을 누른 범위는 bounds에 유지한다. 현재 화면은 viewportBounds에 보낸다.

```json
{
  "searchCondition": {
    "bounds": {
      "swLat": 37.53,
      "swLng": 126.89,
      "neLat": 37.58,
      "neLng": 126.96
    }
  },
  "zoomLevel": 14,
  "viewportBounds": {
    "swLat": 37.54,
    "swLng": 126.9,
    "neLat": 37.57,
    "neLng": 126.95
  }
}
```

**반경 검색 응답 예시**

```json
{
  "totalElements": 501,
  "viewportDependent": false,
  "markers": [
    {
      "meetupId": "550e8400-e29b-41d4-a716-446655440000",
      "latitude": 37.56,
      "longitude": 126.93,
      "currentParticipants": 2,
      "maxParticipants": 4
    }
  ],
  "clusters": [
    {
      "clusterId": "v1:16:55873:25381",
      "latitude": 37.5551,
      "longitude": 126.9227,
      "meetupCount": 500
    }
  ]
}
```

### 16-3~16-8. 응답과 앱 처리

예시는 같은 공개점의 모임 500건과 다른 격자의 모임 1건이다. 검색 결과가 총 500건이라면 같은 좌표라도 서버는 개별 핀으로 보낸다.

- totalElements: 원래 검색 전체 건수. 개별 핀 수 + 묶음별 meetupCount 합으로 계산하며 별도 COUNT를 추가하지 않는다. 목록 헤더에는 목록 pagination.totalElements를 사용한다.
- markers[]: meetupId(UUID), 공개 latitude·longitude(숫자), currentParticipants·maxParticipants(정수). 제목·직무·주소·신청 상태는 상세 또는 목록에서 조회한다.
- clusters[]: clusterId(불투명 문자열), 대표 공개 latitude·longitude, meetupCount(2 이상 정수). 대표점은 공개점 평균에 가까운 구성 공개점으로 한다. 앱은 ID를 파싱하지 않는다. 한 응답에 여러 격자 레벨이 있어 전역 gridLevel은 부정확하고, 앱에서 개별 레벨로 판단할 동작도 없어 항목별 값도 제외한다.
- viewportDependent(boolean 필수): 현재 화면이 바뀌면 같은 줌에서도 결과를 다시 받아야 하는지 나타낸다. 서버 알고리즘 이름인 mode는 제외한다. 앱은 배열만으로 화면 우선 집계와 일반 집계를 구별할 수 없으므로 이 한 가지 정보만 추가한다.
- 화면 조작 종료 시: clusters가 비었으면 로컬 재병합만 한다. 묶음이 있으면 정수 zoomLevel 변경 시 마커 재조회, viewportDependent=true일 때는 같은 줌의 표시 영역 변경도 재조회한다. 조작 전후 최종 조건이 같으면 요청하지 않는다. 이전 요청이 늦게 끝나도 최신 응답을 덮지 않는다.
- `zoomLevel`은 0~22 정수다. SDK 줌을 이 값으로 환산하는 규칙은 앱 연동 시 확인한다. 화면 이동만으로 목록을 다시 조회하지 않는다. 검색·필터 변경 시 두 API를 갱신하고, 정렬·스크롤은 목록만 갱신한다.
- 빈 결과: 200, totalElements=0, viewportDependent=false, markers=[], clusters=[]. 배열과 응답 필드는 항상 존재한다. 400 VALIDATION_ERROR: 공통 검색 조건 오류, 줌·화면 좌표 누락 또는 범위 위반. 인증 오류는 기존 계약을 따른다.

## 17. 클러스터 목록 API

### POST /api/local-interview-meetups/cluster-search

여러 격자 ID와 개별 모임 ID를 한 번에 전달하기 위해 조회 전용 POST를 사용한다. 마커와 동일한 searchCondition과 선택한 filters를 유지한다. zoomLevel과 viewportBounds는 보내지 않는다. 위 예시의 두 항목을 앱이 재병합했다면 다음처럼 요청한다.

```json
{
  "clusterIds": [
    "v1:16:55873:25381"
  ],
  "meetupIds": [
    "550e8400-e29b-41d4-a716-446655440000"
  ],
  "searchCondition": {
    "radius": {
      "latitude": 37.5551,
      "longitude": 126.9227,
      "radiusMeters": 10000,
      "centerType": "REGION"
    }
  },
  "sort": "DISTANCE",
  "page": 1,
  "size": 20
}
```

- `clusterIds`, `meetupIds`는 둘 다 필수 문자열 배열이다. 같은 응답의 원본 ID를 사용하고 미사용 배열은 `[]`로 보낸다. 둘 다 비어 있으면 400이다. 격자는 `v1:level:x:y`(레벨 0~24, `0 ≤ x,y < 2^level`, 불필요한 선행 0 금지), 모임은 UUID다. 혼합 레벨은 허용하되 부모와 자손을 함께 선택할 수 없다.
- 두 배열 길이 합은 중복 제거 전 1~1,000이다. 한도 초과 시 400이다. 격자와 개별 ID가 겹치거나 같은 ID가 반복돼도 모임당 한 번만 센다.
- 선택 격자들의 합집합 또는 명시한 개별 ID에 해당하는 모임만 남기고, 원래 검색 범위·필터·현재 노출 정책을 다시 적용한다. 합친 격자의 외접 사각형으로 대체하지 않는다. 검색 시점 이후 변경은 허용한다.
- 공통 노출: 시작 전, 미취소, 미숨김. 내가 차단한 방장은 제외한다. 방장이 나를 차단한 경우에는 신청 이력이 있으면 유지한다. 모집 마감만으로 제외하지 않는다. 각 응답 안의 판정 시각은 하나로 고정한다.
- 성공 200: 기존 GetLocalInterviewMeetupsResponse를 재사용한다. meetups 항목은 meetupId, title, jobCategory, jobRole(비개발 직군 null), interviewType, experienceLevel, startsAt, recruitDeadline, distanceMeters, currentParticipants, maxParticipants, addressLabel, 공개 latitude·longitude다. 날짜·시간은 ISO 8601, 거리는 정수 m이며 영역 검색은 null이다.
- page 기본 1(1 이상), size 기본 20(1~50). 반경 정렬은 DISTANCE 기본, STARTS_AT 허용. 선택 기준이 같으면 다른 기준 순, 이후 meetupId 오름차순이다. 영역은 STARTS_AT 후 meetupId 오름차순이다. 선택 당시와 달라져도 최신 결과를 사용하고 건수 차이만으로 재시도하지 않는다.
- pagination은 선택된 집합 기준이다. 모집 취소 등으로 전부 사라졌거나 원래 검색 조건과 겹치지 않으면 200 빈 목록이다. 차단 사유를 구별하지 않는다.

**빈 결과 예시**

```json
{
  "meetups": [],
  "pagination": {
    "page": 1,
    "size": 20,
    "totalElements": 0,
    "totalPages": 0,
    "hasNext": false
  }
}
```

### 두 POST의 오류

- `400 VALIDATION_ERROR`: 범위 누락·중복, 좌표·줌·필터·선택 ID 오류, 영역 거리순, 페이지 범위 초과 등. 알 수 없는 필드, 중복 키, JSON 뒤 추가 값, 명시적 null, 정수 대신 문자열·소수, enum 대신 숫자도 거부한다. 오류는 `success=false`, `data=null`, `error` 코드로 구분한다.
- 인증 실패는 401이다. 계정 검사에서 동네면접 정지는 `403 LOCAL_INTERVIEW_SUSPENDED`, 탈퇴 등 사용자 부재는 `404 USER_NOT_FOUND`다. 모임의 차단·숨김은 사유를 노출하지 않고 결과에서 제외한다.

## 18. 두 API 공통 정책과 호환성

**18-1 위치 이용 기록**: 기존 서버 기준을 따른다. 내 위치(DEVICE)를 검색 중심으로 실제 사용한 조회마다 MEETUP_SEARCH 이용 사실을 남기고 좌표는 저장하지 않는다. 목록·마커·클러스터 조회는 독립 호출이므로 한 화면에서 발생해도 대표 1건으로 합치지 않는다. 인증·검증 단계에서 거절된 요청은 제외한다. REGION·영역 검색·표시용 viewportBounds만으로 DEVICE 사용을 추정하지 않는다. 앱은 위치 출처를 유지하고 기존 목록 GET에도 지역 검색 시 REGION을 명시한다.

**18-2 재시도**: 두 POST는 조회 전용이다. 앱은 같은 진행 중 요청을 합치고, 일시적인 네트워크 오류나 502·503·504만 지연 후 1회 재시도한다. 인증 만료는 토큰 갱신 성공 후 1회 재전송하고 일반 재시도와 겹치지 않게 한다. 검증 실패·사용자 취소·이전 화면 요청은 재시도하지 않는다. 서버가 기기 위치로 조회를 다시 실행하면 이용 기록도 남긴다. 재시도를 이유로 기존 기록을 삭제하거나 실제 이용을 생략하지 않는다.

**18-3 개인정보와 캐시**: 두 POST의 컨트롤러는 본문 검증 전에 `Cache-Control: private, no-store`를 설정한다. 앱은 결과를 화면 메모리에만 유지하고 계정 전환·로그아웃 시 제거한다. 사용자·검색조건·필터와 표시 조건 또는 선택 ID·정렬·페이지를 구분한다. 배포 전 서버·프록시·앱·오류 추적 로그에 좌표, 토큰, 본문과 원본 조회 키가 남지 않는지 확인한다.

**18-4 기존 앱 호환**: 기존 목록·상세 GET 계약은 유지한다. 신규 POST 연동 시 목록 페이지 기반 핀 생성, 묶음 탭 자동 확대, 줌 17 병합 해제 동작을 교체한다. 목록에 없는 핀도 ID로 상세 조회한다. 목록과 마커의 독립 조회 시차만으로 재조회하지 않는다.

**출시 전 검증:** 기존 GET과 마커의 전체 집합을 경력 4등급 및 필터 생략별로 대조한다. 클러스터 목록은 선택한 부분집합과 대조한다. DEVICE·REGION별 기록 건수, 토큰 갱신과 재시도 횟수, 계정 전환 시 이전 결과 미노출을 확인한다.

### 인수 기준 및 검증 계획

1. 같은 검색 상태 25건에서 목록 20+5, 마커 구성 ID 25개가 일치한다. 정렬·스크롤은 마커 요청 0회다.
2. N과 N+1, 예산 B와 B+1, 동일 좌표와 경계 위의 점에서 중복·누락 0건. 모든 응답에서 대표점은 구성원의 공개점이다.
3. 재병합한 격자 2개와 개별 ID 1개를 탭하면 원래 검색 범위 안의 합집합만 표시한다. 동일 줌 이동과 확대가 검색 범위를 바꾸지 않는다.
4. 서버 묶음 상태에서 줌 14→15→14가 한 조작이면 최종 조건이 같을 때 추가 요청 0회. 응답 순서가 뒤집혀도 이전 결과가 새 화면을 덮지 않는다.
5. 탭 전 취소·차단·시작 경과를 반영한다. 앱은 목록에 내려받지 않은 개별 핀도 ID로 상세 조회한다.
6. Android·iOS 연동 시 화면 경계, 프레임, 줌 왕복 호출 수를 확인한다. 서버 집계·트랜잭션 결정과 종료된 성능 실험은 [구현 계획](../superpowers/plans/meetup-map.md)을 참조한다.

## 후속 확인

- Controller 테스트와 REST Docs는 작업 트리에 있다. 최종 변경본에서 `./gradlew test`, `./gradlew openapi3`로 회귀와 계약을 검증한다. PostgreSQL 고유 동작은 H2로 판정하지 않는다.
- 앱 연동 후 위치 권한 거부, 빈 결과, 재시도, 첫 페이지 밖의 핀 선택, 상세 복귀를 확인한다.
