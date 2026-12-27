package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.dto.request.CreateMeetupReportRequest;
import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportReason;
import app.mockly.domain.meetup.repository.MeetupReportRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MeetupReportService {

    private final MeetupAccessService accessService;
    private final MeetupAccessPolicy accessPolicy;
    private final MeetupReportRepository reportRepository;
    private final UserRepository userRepository;

    @Transactional
    public void report(UUID userId, UUID meetupId, CreateMeetupReportRequest request) {
        MeetupAccess access = accessService.open(userId, meetupId);
        String detail = request.detail() != null && !request.detail().isBlank() ? request.detail().trim() : null;
        if (request.reason() == MeetupReportReason.OTHER && detail == null) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "기타(OTHER) 사유에는 설명(detail)이 필요합니다.");
        }

        User reporter = userRepository.getReferenceById(userId);
        if (request.participantId() != null) {
            reportRepository.save(MeetupReport.ofParticipant(
                    accessService.findTarget(access, request.participantId()), reporter, request.reason(), detail));
            return;
        }
        if (!accessPolicy.isGranted(access.relation(), MeetupPermission.REPORT_MEETUP)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "내가 만든 모임은 신고할 수 없습니다.");
        }
        reportRepository.save(MeetupReport.ofMeetup(access.meetup(), reporter, request.reason(), detail));
    }
}
