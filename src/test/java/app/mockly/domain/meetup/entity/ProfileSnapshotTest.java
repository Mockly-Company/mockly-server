package app.mockly.domain.meetup.entity;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant.ProfileSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileSnapshotTest {

    @Test
    @DisplayName("개발자는 직군·직무·연차로 스냅샷을 만든다")
    void developer() {
        assertThat(ProfileSnapshot.from(user("DEVELOPER", "FRONTEND", 4)))
                .contains(new ProfileSnapshot(MeetupJobCategory.DEVELOPER, MeetupJobRole.FRONTEND, 4));
    }

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({"DESIGNER,", "DESIGNER,UX", "PRODUCT_MANAGER,FRONTEND"})
    @DisplayName("개발자가 아니면 직무 없이 만든다")
    void nonDeveloper_hasNoJobRole(String jobCategory, String jobRole) {
        assertThat(ProfileSnapshot.from(user(jobCategory, jobRole, 1)))
                .contains(new ProfileSnapshot(MeetupJobCategory.valueOf(jobCategory), null, 1));
    }

    @ParameterizedTest(name = "{0} / {1} / {2}")
    @CsvSource({
            ",BACKEND,3",
            "마케터,BACKEND,3",
            "DEVELOPER,,3",
            "DEVELOPER,게임 서버,3",
            "DEVELOPER,BACKEND,"
    })
    @DisplayName("비어 있거나 알 수 없는 값이 있으면 지어내지 않고 비워 둔다")
    void incompleteProfile_isEmpty(String jobCategory, String jobRole, Integer experienceYears) {
        assertThat(ProfileSnapshot.from(user(jobCategory, jobRole, experienceYears))).isEmpty();
    }

    @ParameterizedTest(name = "{0}년 = {1}")
    @CsvSource({"0,ENTRY", "1,JUNIOR", "2,JUNIOR", "3,MID", "5,MID", "6,SENIOR"})
    @DisplayName("경력 수준은 연차에서 계산한다")
    void experienceLevel_followsYears(int years, MeetupExperienceLevel expected) {
        ProfileSnapshot profile = new ProfileSnapshot(MeetupJobCategory.DEVELOPER, MeetupJobRole.BACKEND, years);

        assertThat(profile.experienceLevel()).isEqualTo(expected);
    }

    private User user(String jobCategory, String jobRole, Integer experienceYears) {
        return User.builder()
                .name("닉네임")
                .jobCategory(jobCategory)
                .jobRole(jobRole)
                .experienceYears(experienceYears)
                .build();
    }
}
