package app.mockly.domain.meetup;

import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.MeetupExperienceLevel;
import app.mockly.domain.meetup.entity.MeetupInterviewType;
import app.mockly.domain.meetup.entity.MeetupJobCategory;
import app.mockly.domain.meetup.entity.MeetupLocationStatus;
import app.mockly.domain.meetup.entity.MeetupMeetingType;
import app.mockly.domain.meetup.entity.UserBlock;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import app.mockly.domain.meetup.service.UserBlockService;
import app.mockly.global.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
    private UserBlockService blockService;

    @Autowired
    private TransactionTemplate transaction;

    private User host;
    private User applicant;

    @BeforeEach
    void setUp() {
        host = saveUser("concurrency-host");
        applicant = saveUser("concurrency-applicant");
    }

    @AfterEach
    void tearDown() {
        blockRepository.deleteAllInBatch();
        meetupRepository.deleteAllInBatch(meetupRepository.findTop50ByHost_IdOrderByCreatedAtDesc(host.getId()));
        userRepository.deleteById(host.getId());
        userRepository.deleteById(applicant.getId());
    }

    @Test
    @DisplayName("모임을 잠글 때 방장의 사용자 행은 잠그지 않는다: 잠그면 서로의 모임에 동시에 신청할 때 교착된다")
    void lockingMeetup_leavesHostUnlocked() {
        LocalInterviewMeetup meetup = saveMeetup();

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

        CompletableFuture<Void> second = transaction.execute(first -> {
            blockService.unblock(host.getId(), block.getId());
            blockRepository.flush();

            CompletableFuture<Void> waiting = CompletableFuture.runAsync(
                    () -> blockService.unblock(host.getId(), block.getId()));
            assertThatThrownBy(() -> waiting.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return waiting;
        });

        assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOf(BusinessException.class)
                .hasMessage("차단 기록을 찾을 수 없습니다.");
    }

    private User saveUser(String key) {
        return userRepository.save(User.builder()
                .email(key + "@mockly.app")
                .name("모의면접메이트")
                .provider(OAuth2Provider.GOOGLE)
                .providerId("google-" + key)
                .build());
    }

    private LocalInterviewMeetup saveMeetup() {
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
                .maxParticipants(4)
                .build());
    }
}
