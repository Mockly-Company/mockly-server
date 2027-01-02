# 동네면접 지도 검색 API 연동 안내 (에픽 #10)

## 1. 변경 개요

목록은 한 페이지씩 받고, 지도는 **마지막 검색 범위 전체**를 표시합니다. 예를 들어 검색 결과가 25건이면 목록 첫 페이지에는 20건이 나오지만 지도에는 25건이 모두 반영됩니다. 목록을 끝까지 받을 필요가 없습니다.

| 화면 동작 | 기존 안내 | 이번 연동 |
| --- | --- | --- |
| 검색 | 목록에 있는 모임으로 핀 생성 | 목록 GET과 마커 POST를 같은 조건으로 각각 호출 |
| 개별 핀 선택 | 목록에서 모임 찾기 | 목록에 없어도 핀의 `meetupId`로 상세 GET 호출 |
| 묶음 선택 | 확대해서 핀 분리 | 줌을 유지하고 선택한 모임들로 하단 목록 교체 |
| 모임 생성 | 주소 라벨 입력 | 공개 지역명과 상세 주소를 분리 |

이 문서는 서버 브랜치의 연동 기준입니다. 운영 배포 여부는 별도로 확인합니다. 신청·심사·차단은 [에픽 #10 안내](epic-10-local-interview-meetups.md)를 따릅니다. 지역·역 자동완성과 지도 SDK 선택은 이번 변경에 포함하지 않습니다.

## 2. API 변경 사항

기본 경로는 `/api/local-interview-meetups`입니다. 모든 요청에 `Authorization: Bearer {accessToken}`을 보내고, 두 조회 POST에는 `Content-Type: application/json`을 지정합니다. 성공은 HTTP 200이며 아래 응답 예시는 공통 응답의 `data`만 표시합니다.

### 2.1 목록: `GET /api/local-interview-meetups` (유지)

목록은 쿼리 파라미터를 사용합니다. 같은 조건을 두 POST에 보낼 때는 아래와 같이 묶습니다.

| 조건 | GET 쿼리 | POST 본문 |
| --- | --- | --- |
| 반경 | `latitude`, `longitude`, `centerType`, `radiusMeters` | `searchCondition.radius` 안에 전달 |
| 영역 | `swLat`, `swLng`, `neLat`, `neLng` | `searchCondition.bounds` 안에 전달 |
| 필터 | 각 필드를 개별 전달 | `filters` 안에 전달 |
| 목록 정렬·페이지 | `sort`, `page`, `size` | 클러스터 목록에만 최상위 필드로 전달 |

반경과 영역은 **하나만** 보냅니다. 반경의 중심이 내 위치면 `DEVICE`, 선택한 지역·역이면 `REGION`입니다. GET은 생략 시 `DEVICE`이고 POST는 필수입니다. 기기 위치 권한이 없으면 임의 좌표를 `DEVICE`로 보내지 않습니다. 지역 선택 또는 영역 검색을 사용합니다. 기기 위치를 사용한 조회마다 이용 기록이 남습니다.

- 반경은 정수 1~50,000m, 기본 3,000m입니다. 10km를 표시하려면 목록과 지도 모두 `10000`을 보냅니다.
- 영역은 남서·북동 좌표 네 개가 필요합니다. 위도는 -90~90, 경도는 -180~180이며 남서 값이 북동 값보다 클 수 없습니다.
- 반경은 `DISTANCE`(기본) 또는 `STARTS_AT`, 영역은 `STARTS_AT`만 사용합니다. 영역으로 바꿀 때 거리순을 해제합니다. `distanceMeters`는 반경 중심에서 공개 좌표까지의 정수 m이며 영역에서는 `null`입니다. 지역 검색 거리를 ‘내 위치에서’로 표시하지 않습니다.
- 두 목록 모두 `page`는 1부터, `size`는 기본 20, 최대 50입니다. `pagination.hasNext`가 참일 때만 다음 페이지를 요청합니다.

| 필터 | 허용값 |
| --- | --- |
| `jobCategory` | `DEVELOPER`, `DESIGNER`, `PRODUCT_MANAGER` |
| `jobRole` | `BACKEND`, `FRONTEND`, `AI_ML`, `DATA_ENGINEERING` |
| `interviewType` | `TECHNICAL`, `CULTURE_FIT`, `PORTFOLIO` |
| `experienceLevel` | `ENTRY`, `JUNIOR`, `MID`, `SENIOR` |

각 필터는 한 값만 선택합니다. 여러 필터를 보내면 모두 만족하는 모임을 찾습니다. ‘전체’는 필드를 생략합니다. 와이어프레임의 경력 3구간이나 복수 선택 배열을 보내지 않습니다.

### 2.2 전체 마커: `POST /api/local-interview-meetups/markers` (신규)

아래 예시는 지역 중심 10km 검색입니다. 같은 조건의 목록 요청은 다음과 같습니다.

```http
GET /api/local-interview-meetups?latitude=37.5551&longitude=126.9227&centerType=REGION&radiusMeters=10000&jobRole=FRONTEND&sort=DISTANCE&page=1&size=20
```

**마커 요청**: 현재 화면인 `viewportBounds`와 정수 `zoomLevel`(0~22)은 항상 보냅니다. 정렬과 페이지는 보내지 않습니다.

```json
{
  "searchCondition": {
    "radius": { "latitude": 37.5551, "longitude": 126.9227, "centerType": "REGION", "radiusMeters": 10000 }
  },
  "filters": { "jobRole": "FRONTEND" },
  "zoomLevel": 14,
  "viewportBounds": { "swLat": 37.54, "swLng": 126.90, "neLat": 37.57, "neLng": 126.95 }
}
```

**응답**: 아래는 핀 1개와 모임 500개가 든 묶음 1개입니다.

```json
{
  "totalElements": 501,
  "viewportDependent": false,
  "markers": [
    { "meetupId": "550e8400-e29b-41d4-a716-446655440000", "latitude": 37.56, "longitude": 126.93, "currentParticipants": 2, "maxParticipants": 4 }
  ],
  "clusters": [
    { "clusterId": "v1:16:55873:25381", "latitude": 37.5551, "longitude": 126.9227, "meetupCount": 500 }
  ]
}
```

- 개별 핀은 참여 인원과 정원(`2 / 4`), 묶음은 모임 수(`500`)를 표시합니다. 묶음의 좌표는 대표 모임의 공개 좌표입니다. 좌표가 같아도 ID가 다르면 별도 모임입니다.
- `totalElements`는 개별 핀 수와 모든 `meetupCount`의 합입니다. 빈 결과는 두 배열이 모두 `[]`입니다. 서버의 집계 전환 건수를 앱에 고정하지 않습니다.
- **‘이 지역 검색’**을 누르면 당시 화면 좌표를 `searchCondition.bounds`에 복사하고 `radius`를 제거합니다. 이후 지도를 움직여도 이 값을 덮어쓰지 않습니다. 다음 예시는 검색 후 동쪽으로 이동한 상태입니다.

```json
{
  "searchCondition": {
    "bounds": { "swLat": 37.54, "swLng": 126.90, "neLat": 37.57, "neLng": 126.95 }
  },
  "filters": { "jobRole": "FRONTEND" },
  "zoomLevel": 14,
  "viewportBounds": { "swLat": 37.54, "swLng": 126.92, "neLat": 37.57, "neLng": 126.97 }
}
```

### 2.3 선택한 묶음의 목록: `POST /api/local-interview-meetups/cluster-search` (신규)

묶음을 누르면 자동 확대하지 않습니다. 원래 검색 조건과 필터를 유지합니다. 현재 화면 좌표와 줌은 보내지 않습니다. 아래 예시는 2.2의 반경 검색에서 서버 묶음만 선택한 경우입니다.

```json
{
  "clusterIds": ["v1:16:55873:25381"],
  "meetupIds": [],
  "searchCondition": {
    "radius": { "latitude": 37.5551, "longitude": 126.9227, "centerType": "REGION", "radiusMeters": 10000 }
  },
  "filters": { "jobRole": "FRONTEND" },
  "sort": "DISTANCE",
  "page": 1,
  "size": 20
}
```

| 사용자가 누른 묶음 | `clusterIds` | `meetupIds` |
| --- | --- | --- |
| 서버 묶음 | 원본 묶음 ID | `[]` |
| 앱이 개별 핀만 합친 묶음 | `[]` | 원본 모임 ID들 |
| 앱이 서버 묶음과 핀을 합친 묶음 | 원본 묶음 ID들 | 원본 모임 ID들 |

두 배열 모두 필수입니다. 같은 마커 응답에서 받은 ID만 사용합니다. 중복 제거 전 합계는 1~1,000개입니다. 상위 격자와 그 하위 격자를 함께 보내지 않습니다. 앱이 격자 ID를 만들거나 외접 사각형으로 바꾸지 않습니다.

**응답**: 목록 GET과 같은 구조입니다. 아래는 선택 후 한 모임만 남은 경우입니다. 선택 시점의 명단을 고정하지 않습니다.

```json
{
  "meetups": [{
    "meetupId": "550e8400-e29b-41d4-a716-446655440001",
    "title": "연남동 기술 면접 스터디",
    "jobCategory": "DEVELOPER", "jobRole": "FRONTEND",
    "interviewType": "TECHNICAL", "experienceLevel": "JUNIOR",
    "startsAt": "2027-05-02T10:00:00Z", "recruitDeadline": "2027-05-02T09:00:00Z",
    "distanceMeters": 0, "currentParticipants": 2, "maxParticipants": 4,
    "addressLabel": "연남동", "latitude": 37.5551, "longitude": 126.9227
  }],
  "pagination": { "page": 1, "size": 20, "totalElements": 1, "totalPages": 1, "hasNext": false }
}
```

전체가 사라지면 200, `meetups: []`, 전체 건수와 페이지 수는 0입니다. 빈 상태를 표시하고 전체 목록으로 돌아갈 수 있게 합니다. 차단 여부를 추정해 표시하지 않습니다.

### 2.4 상세와 생성

- **상세** `GET /api/local-interview-meetups/{meetupId}`: 기존 경로를 유지합니다. 선택 좌표는 `latitude`, `longitude`입니다. 둘 중 하나라도 없으면 거리는 `null`입니다. 방장과 승인 참여자가 상세에서 받은 실제 좌표를 검색 지도에 덮어쓰지 않습니다.
- **생성** `POST /api/local-interview-meetups`: 기존 자유 입력 대신 `addressLabel`에 단일 지역명만 보냅니다. 예: `연남동`, `상계10동`, `종로1가`. 상세 주소는 `fullAddress`로 분리합니다. 형식이 맞지 않는 기존 지역명은 `지역 비공개`로 표시됩니다. 목록에는 `placeName`이 없습니다.

### 2.5 두 조회 POST의 오류 처리

HTTP 상태와 공통 응답의 `error` 문자열을 사용합니다. 오류일 때 `success`는 false, `data`는 null입니다.

| 응답 | 앱 처리 |
| --- | --- |
| 400 `VALIDATION_ERROR` | 요청 조합과 자료형을 확인합니다. 미사용 필드는 null 대신 생략합니다. 알 수 없는 키, 중복 키, 정수 대신 문자열·소수는 허용하지 않습니다. 같은 요청을 재시도하지 않습니다. |
| 401 | 인증 만료 시 토큰 갱신 성공 후 한 번만 재전송합니다. 일반 재시도와 중복하지 않습니다. |
| 403 `LOCAL_INTERVIEW_SUSPENDED` / 404 `USER_NOT_FOUND` | 이용 정지 또는 계정 상태를 처리합니다. 검색 결과가 0건인 경우와 구분합니다. |
| 일시적 네트워크 오류, 502·503·504 | 잠시 후 한 번만 재시도합니다. 사용자가 취소했거나 이전 화면의 요청이면 중단합니다. |

## 3. 프론트 수정 대상

### 이번 배포 필수

| 사용자 동작 | 목록 | 마커 |
| --- | --- | --- |
| 최초 진입, 현위치, 지역 선택, ‘이 지역 검색’, 필터 변경 | 전체 목록 1페이지 | 같은 범위와 필터로 조회 |
| 정렬 변경 / 무한 스크롤 | 현재 목록의 1페이지 / 다음 페이지 | 재조회 안 함 |
| 같은 줌으로 지도 이동 종료 | 유지 | 서버 묶음이 있고 `viewportDependent=true`일 때만 재조회 |
| 정수 줌 변경 종료 | 유지 | 서버 묶음이 있으면 재조회. 개별 핀뿐이면 앱에서 다시 배치 |
| 개별 핀 / 묶음 탭 | 상세 GET / 클러스터 목록 1페이지 | 지도 위치와 줌 유지 |
| 수동 새로고침, 내 참여 등 관련 상태 변경 | 최신 결과 조회 | 최신 결과 조회 |

- 지도 SDK의 줌을 서버의 0~22 정수로 변환하는 규칙은 앱 연동 시 확인합니다. 조작 전후의 최종 조건이 같거나 개별 핀만 있는 상태에서 지도를 조작했다면 서버에 다시 요청하지 않습니다.
- 주기적 갱신은 하지 않습니다. 진행 중인 동일 요청은 합치고, 이전 검색의 늦은 응답은 버립니다. 마커 요청이 실패해도 목록 첫 페이지로 지도를 대체하지 않습니다.
- 같은 응답에서 터치 영역이 겹치는 항목만 합칩니다. 원본 ID를 보존합니다. 모임 12개 묶음과 8개 묶음, 개별 핀 하나를 합치면 21개입니다. 줌이 바뀌면 원본부터 다시 계산합니다.
- 선택 목록에서는 정렬·추가 조회에도 선택 ID를 유지합니다. 전체 목록으로 돌아갈 때 기존 검색 조건, 정렬, 스크롤, 지도를 복원합니다.
- 헤더는 **현재 목록의** `pagination.totalElements`를 사용합니다. 목록 조회 후 한 모임이 취소되면 목록 25건, 마커 24건일 수 있습니다. 이 차이만으로 재시도하지 않습니다. 상세 접근이 불가능하면 사유를 노출하지 않고 관련 결과를 갱신합니다.
- 두 POST 응답은 `private, no-store`입니다. 화면 메모리에만 보관하고 계정 변경·로그아웃 시 제거합니다. 좌표, 전체 요청 URL, 본문, 토큰을 로그나 오류 추적 도구에 남기지 않습니다.

### 후속 API 대기

지역·역 추천 검색어와 자동완성은 이 API에서 제공하지 않습니다. 지도 조회에 필요한 좌표를 확보하는 기능과 분리합니다.

### 선택 개선 항목

마커와 목록의 오류 상태를 분리해 사용자가 실패한 쪽만 다시 불러올 수 있도록 합니다.

## 4. 호환성 및 확인 기준

기존 목록·상세 GET의 경로와 응답 구조는 유지합니다. 두 POST는 신규입니다. 서버 배포를 확인한 뒤 지도 연동을 활성화합니다. 기존 생성 화면이 상세 주소를 `addressLabel`에 넣는다면 수정이 필요합니다.

- [ ] 같은 시점에 25건을 검색하면 첫 페이지는 20건, 지도는 25건입니다. 추가 5건을 받아도 핀이 늘지 않습니다.
- [ ] 반경 검색 후 지도를 축소해도 검색 범위가 바뀌지 않습니다. ‘이 지역 검색’을 누른 뒤 거리순과 거리 표시가 사라집니다.
- [ ] 묶음이 있는 화면에서 줌 변경과 같은 줌 이동을 구분합니다. 이동만 했을 때는 `viewportDependent`가 참인 경우에만 마커를 받습니다.
- [ ] 같은 좌표의 모임은 묶음 탭으로 목록을 엽니다. 목록 첫 페이지에 없던 개별 핀도 상세를 엽니다.
- [ ] 시작·취소·숨김 모임은 검색에서 제외됩니다. 모집 마감 또는 정원 충족만으로 앱에서 숨기지 않습니다. 차단과 신청 이력 예외는 서버 결과를 따릅니다.
- [ ] 필터 변경 후 이전 응답이 화면을 덮지 않습니다. 계정을 전환하면 이전 계정의 검색 결과와 상세 위치가 남지 않습니다.

필드의 최종 기준은 [지도 REST Docs](../../src/test/java/app/mockly/domain/meetup/controller/docs/MeetupMapDocs.java), [목록·상세 REST Docs](../../src/test/java/app/mockly/domain/meetup/controller/docs/LocalInterviewMeetupDocs.java)와 같은 버전에서 생성한 `openapi3.yaml`입니다. [Mockly Postman 예시](https://www.postman.com/workspace/ce987b84-acaf-46a5-b69f-13ac6b49fc24/collection/11414480-a5fa5b91-e4df-4a28-b497-d58a84dc7512)에서 요청별 사례를 확인할 수 있습니다.
