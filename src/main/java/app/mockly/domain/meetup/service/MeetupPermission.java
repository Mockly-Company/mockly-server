package app.mockly.domain.meetup.service;

/** 모임에서 관계에 따라 갈리는 권한. 누가 가지는지는 {@link MeetupAccessPolicy}가 정한다. */
public enum MeetupPermission {
    /** 장소 이름, 상세 주소, 실제 좌표 */
    VIEW_EXACT_PLACE,
    VIEW_NICKNAMES,
    APPLY,
    LEAVE,
    /** 신청자 목록 보기와 승인·거절 */
    REVIEW_APPLICANTS,
    CANCEL_MEETUP,
    REPORT_MEETUP
}
