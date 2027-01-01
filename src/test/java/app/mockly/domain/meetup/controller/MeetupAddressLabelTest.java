package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetupAddressLabelTest extends MeetupApiTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"서울 마포구 동교로 240 3층 302호", "역삼동 123-4", "101동", "역삼동101동", "연남동\n302호", "행복아파트동",
            "래미안1동", "행복빌딩2동", "연남동1동"})
    void rejectsDetailedAddressInPublicLabel(String label) throws Exception {
        create(createRequest().put("addressLabel", label), hostToken)
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {" 역삼동 ", "상계10동", "종로1가", "한림읍", "서면", "신리"})
    void acceptsLocality(String label) throws Exception {
        create(createRequest().put("addressLabel", label), hostToken)
                .andExpect(status().isCreated());
    }

    @Test
    void masksLegacyLabelButKeepsConfirmedAddressFallback() throws Exception {
        var meetup = saveMeetup("모의면접");
        String legacy = "서울 마포구 동교로 240 3층 302호";
        ReflectionTestUtils.setField(meetup, "addressLabel", legacy);
        ReflectionTestUtils.setField(meetup, "fullAddress", null);
        savePending(meetup, applicantUser);
        saveApproved(meetup, thirdUser);

        search(applicantToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups[0].addressLabel").value("지역 비공개"));
        myMeetups(applicantToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups[0].addressLabel").value("지역 비공개"));
        detail(meetup, applicantToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addressLabel").value("지역 비공개"))
                .andExpect(jsonPath("$.data.fullAddress").value(nullValue()));
        for (String token : new String[]{hostToken, thirdToken}) {
            detail(meetup, token).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.fullAddress").value(legacy));
        }
    }
}
