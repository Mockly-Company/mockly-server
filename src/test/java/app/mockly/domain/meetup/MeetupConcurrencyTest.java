package app.mockly.domain.meetup;

import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.dto.request.CreateUserBlockRequest;
import app.mockly.domain.meetup.dto.request.UpdateMeetupParticipantStatusRequest;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant.ProfileSnapshot;
import app.mockly.domain.meetup.entity.MeetupExperienceLevel;
import app.mockly.domain.meetup.entity.MeetupInterviewType;
import app.mockly.domain.meetup.entity.MeetupJobCategory;
import app.mockly.domain.meetup.entity.MeetupLocationStatus;
import app.mockly.domain.meetup.entity.MeetupMeetingType;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import app.mockly.domain.meetup.entity.UserBlock;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import app.mockly.domain.meetup.service.MeetupParticipationService;
import app.mockly.domain.meetup.service.UserBlockService;
import app.mockly.global.exception.BusinessException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 요청 두 개가 겹치는 상황은 따로 커밋되는 트랜잭션이 있어야 만들 수 있다. 그래서 되돌리지 않고, 만든 데이터를 직접 지운다. */
@SpringBootTest
class MeetupConcurrencyTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LocalInterviewMeetupRepository meetupRepository;

    @Autowired
    private UserBlockRepository blockRepository;

    @Autowired
    private LocalInterviewMeetupParticipantRepository participantRepository;

    @Autowired
    private UserBlockService blockService;

    @Autowired
    private MeetupParticipationService participationService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transaction;

    private User host;
    private User applicant;
    private User other;

    @BeforeEach
    void setUp() {
        host = saveUser("concurrency-host");
        applicant = saveUser("concurrency-applicant");
        other = saveUser("concurrency-other");
    }

    @AfterEach
    void tearDown() {
        blockRepository.deleteAllInBatch();
        participantRepository.deleteAllInBatch();
        meetupRepository.deleteAllInBatch();
        userRepository.deleteAllByIdInBatch(List.of(host.getId(), applicant.getId(), other.getId()));
    }

    @Test
    @DisplayName("모임을 잠글 때 방장의 사용자 행은 잠그지 않는다: 잠그면 서로의 모임에 동시에 신청할 때 교착된다")
    void lockingMeetup_leavesHostUnlocked() {
        LocalInterviewMeetup meetup = saveMeetup(4);

        transaction.executeWithoutResult(hostIsApplyingElsewhere -> {
            userRepository.findByIdForUpdate(host.getId()).orElseThrow();

            CompletableFuture<Void> otherRequest = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(
                    applying -> meetupRepository.findByIdForUpdate(meetup.getId()).orElseThrow()));

            assertThatCode(() -> otherRequest.get(5, TimeUnit.SECONDS)).doesNotThrowAnyException();
        });
    }

    @Test
    @DisplayName("같은 차단을 동시에 두 번 풀면 늦은 요청은 없는 기록과 똑같이 답한다")
    void unblockingTwiceAtOnce_secondIsNotFound() {
        UserBlock block = blockRepository.save(UserBlock.create(host, applicant, null, "모의면접 모임"));

        CompletableFuture<Void> second = overlap(
                () -> blockService.unblock(host.getId(), block.getId()),
                () -> blockService.unblock(host.getId(), block.getId()));

        assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOf(BusinessException.class)
                .hasMessage("차단 기록을 찾을 수 없습니다.");
    }

    @Test
    @DisplayName("마지막 한 자리에 두 사람을 동시에 승인하면 늦은 승인은 거절되고 정원을 넘지 않는다")
    void approvingLastSeatTwiceAtOnce_secondIsRefused() {
        LocalInterviewMeetup meetup = saveMeetup(2);
        UUID first = savePending(meetup, applicant);
        UUID second = savePending(meetup, other);

        CompletableFuture<Void> late = overlap(() -> approve(meetup, first), () -> approve(meetup, second));

        assertThatThrownBy(() -> late.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("정원");
        assertThat(statusOf(first)).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(statusOf(second)).isEqualTo(MeetupParticipationStatus.PENDING);
        assertThat(headcountOf(meetup)).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"스스로 나가기", "방장이 차단", "탈퇴하거나 정지"})
    @DisplayName("확정된 사람이 빠지는 일과 다른 사람을 승인하는 일이 겹쳐도 인원이 어긋나지 않는다")
    void leavingWhileAnotherIsApproved_keepsHeadcount(String how) throws Exception {
        LocalInterviewMeetup meetup = saveMeetup(4);
        UUID leaving = savePending(meetup, applicant);
        UUID joining = savePending(meetup, other);
        approve(meetup, leaving);

        CompletableFuture<Void> late = overlap(() -> approve(meetup, joining), switch (how) {
            case "스스로 나가기" -> () -> participationService.leaveMeetup(applicant.getId(), meetup.getId());
            case "방장이 차단" -> () -> blockService.block(host.getId(), new CreateUserBlockRequest(leaving));
            default -> () -> transaction.executeWithoutResult(
                    status -> participationService.leaveUpcomingMeetups(applicant.getId(), Instant.now()));
        });
        late.get(5, TimeUnit.SECONDS);

        assertThat(statusOf(leaving).isActive()).isFalse();
        assertThat(statusOf(joining)).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(headcountOf(meetup)).isEqualTo(2);
    }

    @Test
    @DisplayName("신청이 끝나기 전에 방장이 차단하면 그 신청까지 거절된다")
    void blockingWhileApplying_rejectsThatApplicationToo() throws Exception {
        UUID earlier = savePending(saveMeetup(4), applicant);
        LocalInterviewMeetup meetup = saveMeetup(4);

        overlap(() -> participationService.joinMeetup(applicant.getId(), meetup.getId(), null),
                () -> blockService.block(host.getId(), new CreateUserBlockRequest(earlier))).get(5, TimeUnit.SECONDS);

        assertThat(participantRepository.findByMeetupIdAndUserId(meetup.getId(), applicant.getId()))
                .get().extracting(LocalInterviewMeetupParticipant::getStatus).isEqualTo(MeetupParticipationStatus.REJECTED);
    }

    @Test
    @DisplayName("차단이 끝나기 전에 온 신청은 기다렸다가 거부된다")
    void applyingWhileBeingBlocked_isRefused() {
        UUID earlier = savePending(saveMeetup(4), applicant);
        LocalInterviewMeetup meetup = saveMeetup(4);

        CompletableFuture<Void> late = overlap(
                () -> blockService.block(host.getId(), new CreateUserBlockRequest(earlier)),
                () -> participationService.joinMeetup(applicant.getId(), meetup.getId(), null));

        assertThatThrownBy(() -> late.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOf(BusinessException.class)
                .hasMessage("모임을 찾을 수 없습니다.");
        assertThat(participantRepository.findByMeetupIdAndUserId(meetup.getId(), applicant.getId())).isEmpty();
    }

    /** 첫 요청이 커밋하기 전에 두 번째 요청을 보낸다. 두 번째는 첫 요청이 끝날 때까지 기다려야 한다. */
    private CompletableFuture<Void> overlap(Runnable first, Runnable second) {
        return transaction.execute(uncommitted -> {
            first.run();
            entityManager.flush();

            CompletableFuture<Void> waiting = CompletableFuture.runAsync(second);
            assertThatThrownBy(() -> waiting.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return waiting;
        });
    }

    private void approve(LocalInterviewMeetup meetup, UUID participantId) {
        participationService.reviewApplicant(host.getId(), meetup.getId(), participantId,
                new UpdateMeetupParticipantStatusRequest(MeetupParticipationStatus.APPROVED));
    }

    private MeetupParticipationStatus statusOf(UUID participantId) {
        return participantRepository.findById(participantId).orElseThrow().getStatus();
    }

    private int headcountOf(LocalInterviewMeetup meetup) {
        return meetupRepository.findById(meetup.getId()).orElseThrow().getCurrentParticipants();
    }

    private UUID savePending(LocalInterviewMeetup meetup, User user) {
        return participantRepository.save(LocalInterviewMeetupParticipant.createApplicant(
                meetup, user, null, ProfileSnapshot.from(user).orElseThrow(), Instant.now())).getId();
    }

    private User saveUser(String key) {
        return userRepository.save(User.builder()
                .email(key + "@mockly.app")
                .name("모의면접메이트")
                .provider(OAuth2Provider.GOOGLE)
                .providerId("google-" + key)
                .jobCategory("DESIGNER")
                .experienceYears(1)
                .build());
    }

    private LocalInterviewMeetup saveMeetup(int maxParticipants) {
        Instant startsAt = Instant.now().plus(2, ChronoUnit.DAYS);
        return meetupRepository.save(LocalInterviewMeetup.builder()
                .host(host)
                .title("모의면접 모임")
                .description("모의면접 스터디 설명입니다.")
                .jobCategory(MeetupJobCategory.DEVELOPER)
                .interviewType(MeetupInterviewType.TECHNICAL)
                .experienceLevel(MeetupExperienceLevel.JUNIOR)
                .locationStatus(MeetupLocationStatus.PLACE_CONFIRMED)
                .meetingType(MeetupMeetingType.OFFLINE)
                .placeName("연남동 스터디카페")
                .addressLabel("연남동")
                .latitude(37.5626)
                .longitude(126.9247)
                .approximateLatitude(37.5653)
                .approximateLongitude(126.9247)
                .startsAt(startsAt)
                .endsAt(startsAt.plus(90, ChronoUnit.MINUTES))
                .recruitDeadline(startsAt.minus(1, ChronoUnit.HOURS))
                .currentParticipants(1)
                .maxParticipants(maxParticipants)
                .build());
    }
}
