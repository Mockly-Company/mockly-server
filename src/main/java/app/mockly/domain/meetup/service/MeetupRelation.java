package app.mockly.domain.meetup.service;

/** 보는 사람과 모임의 관계. 저장하지 않고 모임과 참여 기록에서 그때그때 구한다. */
public enum MeetupRelation {
    HOST,
    APPROVED,
    PENDING,
    /** 신청한 적이 없거나, 거절됐거나, 취소한 사람 */
    NONE
}
