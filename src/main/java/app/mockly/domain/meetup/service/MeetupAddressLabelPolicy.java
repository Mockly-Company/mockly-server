package app.mockly.domain.meetup.service;

import java.util.regex.Pattern;

public final class MeetupAddressLabelPolicy {

    // 단일 지역명만 허용한다. 숫자는 상계10동, 종로1가 같은 행정·법정동 표기에만 쓰인다.
    public static final String LABEL_FORMAT = " *(?![가-힣]*(?:아파트|빌라|오피스텔|빌딩|래미안|번지|호실|동[0-9]))"
            + "[가-힣]{1,8}(?:[읍면리동]|[1-9][0-9]?(?:[·.][1-9][0-9]?)*(?:동|가동?)) *";
    private static final Pattern LABEL = Pattern.compile(LABEL_FORMAT);

    private MeetupAddressLabelPolicy() {
    }

    public static String publicLabel(String label) {
        return label != null && LABEL.matcher(label).matches() ? label.trim() : "지역 비공개";
    }
}
