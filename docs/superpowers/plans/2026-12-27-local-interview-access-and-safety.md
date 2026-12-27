# 동네면접 권한·신고·차단 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 닫힌 PR #60(계정)과 #62(동네면접)를 합친 뒤, 누가 무엇을 보고 할 수 있는지를 서버 한 곳에서 판단하고 모임 취소·신고·차단·관리자 처리·위치 이용 기록까지 갖춘다.

**Architecture:** 계정 역할(`USER`/`ADMIN`)은 `/api/admin/**`에서만 확인한다. 모임 안의 권한은 저장하지 않고 모임과 참여 기록에서 관계(방장·확정·신청 중·관계 없음)를 구해 `MeetupAccessPolicy` 하나로 판단한다. 차단·숨김·취소는 검색 SQL과 상세 조회 양쪽에 같은 규칙으로 건다.

**Tech Stack:** Java 21, Spring Boot 3.5.7, Spring Security, Spring Data JPA, Flyway, PostgreSQL 16(운영), H2(테스트), Spring REST Docs

**Spec:** 앱 저장소(`mockly-mobile`)의 `docs/local-interview-meetup-plan.md` 8.5(신고), 8.6(차단), 8.7(권한). 2026-12-27에 확정했다.

## Global Constraints

- `main`에 push하면 앱이 쓰는 서버에 바로 배포된다. 작업 브랜치에만 올리고 `main` 병합은 따로 정한다.
- 모든 응답은 `ApiResponse<T>`, 오류 코드는 `ApiStatusCode`를 쓴다.
- 차단한 사이의 모임과 관리자가 숨긴 모임은 403이 아니라 404(`모임을 찾을 수 없습니다.`)로 답한다. 한 번이라도 신청하거나 참여한 모임은 언제나 열린다.
- 다른 사람의 `userId`, 이메일은 앱용 API에 내보내지 않는다. 사람은 `participantId`(UUID)로만 가리킨다.
- 잠그는 순서는 사용자(id 순), 모임(id 순)으로 맞춘다. 순서가 다르면 교착이 생긴다.
- V5는 고치지 않는다. 바뀌는 컬럼과 새 테이블은 V6부터 추가한다.
- 새 endpoint와 계약 변경에는 controller 테스트, REST Docs, `docs/frontend/` 안내를 함께 고친다.

## 8.7에 없어서 여기서 정한 것

| 상황 | 정한 것 | 이유 |
| --- | --- | --- |
| 참여자의 직무·연차 | 요청 값을 받지 않고 PR #60의 저장된 프로필만 쓴다. 비어 있으면 만들기와 신청을 `400 PROFILE_REQUIRED`로 거절한다. | 지금은 값이 없으면 `모집 직무 + 신입`을 지어내 저장한다. |
| 경력 수준 | 연차에서 계산한다. | PR #62 S3. 서로 다른 값이 저장될 수 없다. |
| 디자이너·기획자의 직무 | 개발자만 `jobRole`이 필수다. 다른 직군은 무엇을 보내도 null로 저장한다. | 직무 값이 개발자용 네 가지뿐이라 앱에서 만든 디자이너 모임이 `프론트엔드`로 저장된다. |
| 참여 기록의 id | 정수에서 UUID로 바꾼다. | 이제 다른 사람에게 보내는 값이다. 사용자 데이터의 id는 UUID로 한다는 저장소 규칙을 따른다. |
| 영역 검색 + `sort=DISTANCE` | `400 VALIDATION_ERROR` | PR #62 S4. 거리를 잴 기준이 없다. |
| 언제까지 바꿀 수 있나 | 모임이 시작하면 신청·취소·승인·거절·모임 취소를 모두 막고 참여 기록을 고정한다. | 기획서 9.3. 시작한 뒤 차단해도 함께한 기록이 남아 신고할 수 있다. |
| 취소된 모임 | 검색에서 빠지고, 상세는 그대로 보이며 `isCancelled: true`를 보낸다. | 이미 확정된 사람이 취소된 사실을 알아야 한다. |
| 관리자가 숨긴 모임 | 신청하거나 참여한 적이 없으면 상세는 404, 방장과 신청하거나 참여한 사람의 상세와 `내 모임`에는 `isCancelled: true`로 남긴다. | 목록에서 말없이 사라지면 참여자가 약속 장소로 간다. |
| 차단과 `내 모임` | 내가 차단한 방장의 모임은 빼고, 나를 차단한 방장의 모임은 `REJECTED`로 남긴다. | 차단당한 사람이 모르면 약속 장소로 간다. 거절과 똑같이 보여 차단 사실은 드러나지 않는다. |
| 이용 정지 | 동네면접 API 전체를 `403 LOCAL_INTERVIEW_SUSPENDED`로 막고, 예정된 모임과 참여를 탈퇴할 때처럼 취소한다. 정지를 풀어도 되돌리지 않는다. | 정지된 방장의 모임이 열려 있으면 참여자가 그 사람을 만나게 된다. |
| 같은 방장이 같은 곳에서 여는 모임 | 50m 안의 이전 모임이 있으면 그 어림한 위치를 다시 쓴다. | 매번 새로 정하면 여러 모임의 점을 평균 내 실제 위치를 알 수 있다. |
| 위치 이용 기록 | 반경 검색과 상세 거리 계산을 기록한다. `centerType=REGION`이면 지역 검색이므로 기록하지 않고, 값이 없으면 기록한다. | 위치정보법 제2조 5호의 항목(제공받는 자, 취득경로, 일시, 방법). 좌표는 저장하지 않는다. |

## Review Focus

- 신청과 차단이 동시에 들어오는 경우: 어느 쪽이 먼저 끝나도 차단한 사이의 신청이 남지 않아야 한다. (Task 5)
- 탈퇴했지만 액세스 토큰이 아직 살아 있는 다른 기기의 요청: 모임을 만들거나 신청할 수 없어야 한다. (Task 4)
- 형식이 틀린 id나 모르는 신고 사유: 500이 아니라 400이어야 한다. (Task 5)
- 확정됐다가 거절·취소된 사람: 정확한 장소와 이름이 다시 가려져야 한다. (Task 3)
- 관리자 권한을 뺀 직후: 이미 받은 토큰으로도 관리자 API가 막혀야 한다. (Task 6)

---

### Task 1: PR #60 합치기

**Files:** `git diff origin/main...origin/feat/epic-8-account-lifecycle`의 40개 파일. `application.yaml`, `application-preprod.yaml`, `FlywaySchemaMigrationTest.java`만 #62와 겹친다.

- [x] 두 설정 파일은 #62의 `out-of-order: ${FLYWAY_OUT_OF_ORDER:true}`를 남기고 #60의 `oauth.apple`을 더한다.
- [x] `FlywaySchemaMigrationTest`는 두 PR의 검사를 모두 남긴다.
- [x] `./gradlew test` 통과. 여기까지를 병합 커밋으로 남겨 이후 작업과 구분한다.

### Task 2: 프로필, 검증, PR #62 검토 의견

**Files:**

- Create: `V6__meetup_access.sql`
- Modify: `LocalInterviewMeetupParticipant`(`ProfileSnapshot`), `CreateLocalInterviewMeetupRequest`, `CreateMeetupParticipantRequest`, `LocalInterviewMeetupService`, `SpatialDistancePolicy`, `ApiStatusCode`
- Test: `ProfileSnapshotTest`, `LocalInterviewMeetupControllerTest`, `SpatialDistancePolicyTest`, `FlywaySchemaMigrationTest`

**Interfaces — Produces:**

- `record ProfileSnapshot(MeetupJobCategory jobCategory, MeetupJobRole jobRole, int experienceYears)`, `MeetupExperienceLevel experienceLevel()`, `static Optional<ProfileSnapshot> from(User user)`
- `ApiStatusCode.PROFILE_REQUIRED` (400)
- `LocalInterviewMeetupParticipant.getId(): UUID`

**Tests:**

- `from(user)`: 개발자는 직무가 없으면 비어 있음, 디자이너는 직무 없이 성공, 연차가 없거나 모르는 직군이면 비어 있음
- 만들기·신청: 프로필이 없으면 `PROFILE_REQUIRED`, 있으면 저장된 직무와 연차로 기록
- 만들기: 시작 시각이나 모집 마감이 이미 지났으면 400, 개발자인데 직무가 없으면 400, 디자이너는 직무를 보내도 null로 저장
- 영역 검색에 `sort=DISTANCE`면 400
- V6: `idx_meetup_participant_meetup_status`가 있고 두 테이블의 `job_role`이 null을 받는다

### Task 3: 권한 판단과 가리기

**Files:**

- Create: `MeetupRelation`, `MeetupPermission`, `MeetupAccessPolicy`(규칙), `MeetupAccessService`(모임을 찾아 관계를 구하고, 볼 수 없으면 404), `MeetupParticipationService`(신청·취소·신청자 목록·심사를 옮김), `MeetupPlace`
- Modify: `LocalInterviewMeetup`, `LocalInterviewMeetupRepository`, `LocalInterviewMeetupService`, 응답 DTO 4종, `LocalInterviewMeetupController`, `V6__meetup_access.sql`
- Test: `MeetupAccessPolicyTest`, `SpatialDistancePolicyTest`, `MeetupVisibilityTest`

**Interfaces — Produces:**

- `enum MeetupRelation { HOST, APPROVED, PENDING, NONE }`
- `enum MeetupPermission { VIEW_EXACT_PLACE, VIEW_NICKNAMES, APPLY, LEAVE, REVIEW_APPLICANTS, CANCEL_MEETUP, REPORT_MEETUP }`
- `MeetupAccessPolicy`: `relationOf(meetup, viewerId, myRecord)`, `isGranted(relation, permission)`, `canTarget(relation, target)`
- `MeetupAccessService.open(viewerId, meetupId)`, `openForUpdate(viewerId, meetupId)`: `MeetupAccess(meetup, relation, myRecord)`
- `SpatialDistancePolicy.approximate(latitude, longitude, random)`: 200~400m 떨어진 점. `isSamePlace`, `isApproximationOf`
- `PATCH /api/local-interview-meetups/{meetupId}/participants/{participantId}`

**Tests:**

- 8.7 표의 11줄 × 4칸을 `MeetupAccessPolicyTest`에 하나씩 둔다
- 상세: 관계별로 `placeName`·좌표·`fullAddress`·`nickname`·`participantId`를 확인한다. 확정 뒤 취소하면 다시 가려진다
- 검색: 응답에 `placeName`이 없고, 좌표와 거리가 어림한 위치 기준이며 실제 위치에서 200~400m 떨어져 있다
- 같은 방장이 50m 안에서 다시 열면 어림한 위치가 같다
- 신청자 목록에 `userId`가 없고 방장 자신의 `participantId`는 null이다. 다른 모임의 `participantId`로 심사하면 404

### Task 4: 모임 취소와 탈퇴 정리

**Files:**

- Modify: `LocalInterviewMeetup`(`cancelledAt`), `LocalInterviewMeetupController`(`DELETE /{meetupId}`), `LocalInterviewMeetupService`, `MeetupParticipationService`, `UserAccountStateService`, `V6__meetup_access.sql`
- Test: `MeetupCancellationTest`, `UserControllerTest`

**Interfaces — Produces:**

- `MeetupParticipationService.leaveUpcomingMeetups(UUID userId, Instant now)`: 시작 전 모임만 대상으로, 연 모임은 취소하고 참여와 신청은 `CANCELLED`로 바꾼다

**Tests:**

- 방장이 취소하면 검색에서 빠지고, 확정자의 상세와 `내 모임`에 `isCancelled: true`가 온다. 방장이 아니면 403, 이미 시작했으면 400, 두 번 취소해도 성공
- 취소된 모임에는 신청·승인·참여 취소가 400
- 탈퇴하면 예정된 모임은 취소되고 다른 모임의 인원이 줄며, 지난 모임의 기록은 남는다
- 탈퇴한 계정의 토큰으로 만들기와 신청을 하면 404 `USER_NOT_FOUND`

### Task 5: 신고와 차단

**Files:**

- Create: `V7__meetup_reports_and_blocks.sql`, `MeetupReport`, `MeetupReportReason`, `MeetupReportStatus`, `MeetupReportRepository`, `MeetupReportService`, `UserBlock`, `UserBlockRepository`, `UserBlockService`, `UserBlockController`, `CreateMeetupReportRequest`, `CreateUserBlockRequest`, `GetUserBlocksResponse`. 차단은 동네면접에서만 쓰므로 `domain/meetup`에 둔다
- Modify: `LocalInterviewMeetupController`(`POST /{meetupId}/reports`), `LocalInterviewMeetupRepository`, `MeetupAccessPolicy`, `MeetupAccessService`, `GlobalExceptionHandler`
- Test: `MeetupReportControllerTest`, `UserBlockControllerTest`

**Interfaces — Produces:**

- `MeetupAccessPolicy.isHiddenByBlock(meetup, relation, now)`: 내가 방장을 차단했으면 `내 모임`에서 빼되, 함께한 지난 모임(확정된 채 시작한 모임)은 남긴다
- `MeetupParticipationService.separate(meetups, blockerId, blockedId, now)`: 받은 모임(예정된 서로의 모임)에서 내 참여는 `CANCELLED`, 상대의 참여는 `REJECTED`로 바꾼다
- `UserBlockRepository.existsBetween(UUID a, UUID b)`

**Tests:**

- 신고: 모임·방장·참여자 신고 성공, 볼 수 없는 모임과 그 모임에 없는 사람은 404, 내 모임·나·설명 없는 `OTHER`는 400, 같은 사람이 두 번 신고해도 성공, 모르는 사유와 형식이 틀린 `participantId`는 400
- 차단: 8.6 표의 다섯 줄을 양쪽 모두에서 확인하고, 두 번 차단해도 성공하며, 목록은 최근 순이고 이름을 볼 수 없던 때의 차단은 `nickname`이 null이다
- 풀기: 모임이 다시 보이고 취소된 참여는 돌아오지 않는다. 남의 차단은 풀리지 않는다
- 탈퇴하면 그 사람이 얽힌 차단 기록을 지운다

### Task 6: 관리자

**Files:**

- Create: `V8__admin_moderation.sql`, `UserRole`, `AdminAuthorizationManager`, `CustomAccessDeniedHandler`, `domain/admin/**`(`AdminController`, `AdminModerationService`, `AdminAction`, `AdminActionType`, `AdminActionRepository`, 요청·응답 DTO), `LocalInterviewSuspensionInterceptor`
- Modify: `User`(`role`, `localInterviewSuspendedAt`), `LocalInterviewMeetup`(`hiddenAt`), `SecurityConfig`, `WebConfig`, `GlobalExceptionHandler`, `ApiStatusCode`
- Test: `AdminControllerTest`

**Interfaces — Produces:**

- `GET /api/admin/reports?status&page&size`(오래된 순, 신고한 사람 수 포함), `PATCH /api/admin/reports/{reportId}`, `PATCH /api/admin/meetups/{meetupId}`, `PATCH /api/admin/users/{userId}`
- `ApiStatusCode.LOCAL_INTERVIEW_SUSPENDED` (403)

**Tests:**

- 일반 사용자는 403, 로그인하지 않으면 401, 권한을 빼면 같은 토큰으로도 403, 탈퇴한 관리자는 403
- 숨기면 검색과 상세에서 사라지고 `내 모임`에 취소로 보이며, 되돌리면 다시 보인다
- 정지하면 동네면접 API가 403이고 면접 API는 그대로 되며, 예정된 모임과 참여가 취소된다
- 상태가 바뀔 때마다 `admin_action`에 한 줄이 남고, 같은 상태로 다시 요청하면 남지 않는다

### Task 7: 위치 이용 기록

**Files:**

- Create: `V9__location_usage_record.sql`, `LocationUsageRecord`, `LocationUsagePurpose`, `LocationAcquisitionRoute`, `LocationUsageRecordRepository`, `MeetupSearchCenterType`
- Modify: `LocalInterviewMeetupController`, `MeetupSearchCriteria`, `LocalInterviewMeetupService`
- Test: `LocationUsageRecordTest`

**Tests:** 반경 검색은 한 줄 기록, `centerType=REGION`과 영역 검색은 기록 없음, 상세에 좌표를 보내면 기록, 검색이 400이면 기록 없음, 테이블에 좌표 컬럼 없음

### Task 8: 검증과 문서

- [x] PostgreSQL 16에 V1~V9를 적용하고 `ddl-auto: validate`로 전체 테스트를 실행한다
- [x] 같은 DB에서 신청·취소·승인·차단·모임 취소를 동시에 반복 실행해, 차단한 사이의 신청이 남지 않고 인원이 확정자 수와 같은지 확인한다
- [x] `docs/frontend/epic-10-local-interview-meetups.md`를 최종 계약으로 고친다. 운영 안내(첫 관리자 지정, 신고 처리)는 비공개인 `mockly-knowledge`에 둔다
- [x] `./gradlew clean build openapi3`

**PostgreSQL에서만 드러나 고친 것**

- 모임을 잠그는 쿼리가 방장을 함께 읽어 방장의 `users` 행까지 잠갔다. 두 사람이 서로의 모임에 동시에 신청하면 교착이 생겨, 모임만 잠그고 방장은 잠근 뒤에 읽게 했다.
- 같은 차단을 동시에 두 번 풀면 500이 났다. 조건을 붙인 `DELETE` 한 번으로 바꿔 두 번째 요청은 404로 답한다.

두 경우 모두 `MeetupConcurrencyTest`로 확인한다. 전체 테스트는 H2에서 통과한다. PostgreSQL에서는 8건이 실패하는데, V1이 넣는 기본 플랜과 테스트 데이터가 겹치거나 테스트가 `Instant`를 타입 없이 넘기는 경우이고 코드 문제는 아니다.

**PR 검토에서 고친 것**

- 방장이 먼저 차단하거나 관리자가 모임을 숨기면 신청하거나 참여한 사람이 신고할 수 없었다. 기록이 있는 모임은 언제나 열리게 했다.
- 차단당한 사람의 `내 모임`에는 거절로 보이는데 상세는 404라 차단당한 것이 드러났다. 거절된 사람과 모든 응답이 같은지 테스트로 비교한다.
- 탈퇴한 계정의 남은 토큰으로 조회와 신고를 할 수 있었다. 있을 수 없는 좌표는 그대로 계산했고, 너무 큰 `page`는 500이었다.
- 잠금이나 트랜잭션이 빠져도 테스트가 통과했다. 겹치는 요청은 `MeetupConcurrencyTest`에, 요청마다 따로 커밋하는 전체 흐름은 `MeetupFlowTest`에 추가했다.
