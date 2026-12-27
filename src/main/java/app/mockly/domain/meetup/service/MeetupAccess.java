package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;

import java.util.UUID;

/** @param myRecord 보는 사람의 참여 기록. 없으면 null */
public record MeetupAccess(
        LocalInterviewMeetup meetup,
        UUID viewerId,
        MeetupRelation relation,
        LocalInterviewMeetupParticipant myRecord
) {
}
