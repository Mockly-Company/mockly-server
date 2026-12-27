package app.mockly.domain.meetup.entity;

public enum MeetupReportStatus {
    RECEIVED,
    /** 문제가 확인돼 조치했다. */
    RESOLVED,
    /** 조치할 문제가 없었다. */
    DISMISSED
}
