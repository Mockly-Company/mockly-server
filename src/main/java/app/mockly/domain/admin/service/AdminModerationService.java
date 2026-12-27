package app.mockly.domain.admin.service;

import app.mockly.domain.admin.dto.request.UpdateAdminMeetupRequest;
import app.mockly.domain.admin.dto.request.UpdateAdminReportRequest;
import app.mockly.domain.admin.dto.request.UpdateAdminUserRequest;
import app.mockly.domain.admin.dto.response.GetAdminReportsResponse;
import app.mockly.domain.admin.entity.AdminAction;
import app.mockly.domain.admin.entity.AdminActionType;
import app.mockly.domain.admin.repository.AdminActionRepository;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.MeetupReportRepository;
import app.mockly.domain.meetup.repository.MeetupReportRepository.ReporterCountProjection;
import app.mockly.domain.meetup.service.MeetupParticipationService;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 신고 처리. 상태가 실제로 바뀔 때만 처리 기록을 한 줄 남긴다. */
@Service
@RequiredArgsConstructor
public class AdminModerationService {

    private static final int MAX_PAGE_SIZE = 100;

    private final MeetupReportRepository reportRepository;
    private final LocalInterviewMeetupRepository meetupRepository;
    private final UserRepository userRepository;
    private final AdminActionRepository actionRepository;
    private final MeetupParticipationService participationService;

    @Transactional(readOnly = true)
    public GetAdminReportsResponse getReports(MeetupReportStatus status, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE || page > Integer.MAX_VALUE / size) {
            throw new BusinessException(
                    ApiStatusCode.VALIDATION_ERROR,
                    "page나 size가 범위를 벗어났습니다. size는 최대 " + MAX_PAGE_SIZE + "입니다."
            );
        }
        Page<MeetupReport> reports = reportRepository.findAllByStatusWithTarget(status, PageRequest.of(page - 1, size));
        return GetAdminReportsResponse.of(reports, countReporters(reports.getContent()));
    }

    @Transactional
    public void updateReport(UUID adminId, UUID reportId, UpdateAdminReportRequest request) {
        MeetupReport report = reportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "신고를 찾을 수 없습니다."));
        if (report.getStatus() == request.status()) {
            return;
        }

        report.updateStatus(request.status());
        AdminActionType type = switch (request.status()) {
            case RECEIVED -> AdminActionType.REPORT_REOPENED;
            case RESOLVED -> AdminActionType.REPORT_RESOLVED;
            case DISMISSED -> AdminActionType.REPORT_DISMISSED;
        };
        actionRepository.save(AdminAction.create(adminId, type, reportId, request.note()));
    }

    @Transactional
    public void updateMeetup(UUID adminId, UUID meetupId, UpdateAdminMeetupRequest request) {
        LocalInterviewMeetup meetup = meetupRepository.findByIdForUpdate(meetupId)
                .orElseThrow(() -> new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "모임을 찾을 수 없습니다."));
        if (meetup.isHidden() == request.hidden()) {
            return;
        }

        if (request.hidden()) {
            meetup.hide(Instant.now());
        } else {
            meetup.restore();
        }
        AdminActionType type = request.hidden() ? AdminActionType.MEETUP_HIDDEN : AdminActionType.MEETUP_RESTORED;
        actionRepository.save(AdminAction.create(adminId, type, meetupId, request.note()));
    }

    /** 정지하면 예정된 모임과 참여도 취소한다. 그대로 두면 다른 참여자가 정지된 사람을 만나게 된다. */
    @Transactional
    public void updateUser(UUID adminId, UUID userId, UpdateAdminUserRequest request) {
        User user = userRepository.findByIdForUpdate(userId)
                .filter(existing -> !existing.isDeleted())
                .orElseThrow(() -> new BusinessException(ApiStatusCode.USER_NOT_FOUND));
        if (user.isLocalInterviewSuspended() == request.localInterviewSuspended()) {
            return;
        }

        if (request.localInterviewSuspended()) {
            Instant now = Instant.now();
            user.suspendLocalInterview(now);
            participationService.leaveUpcomingMeetups(userId, now);
        } else {
            user.unsuspendLocalInterview();
        }
        AdminActionType type = request.localInterviewSuspended()
                ? AdminActionType.USER_SUSPENDED
                : AdminActionType.USER_UNSUSPENDED;
        actionRepository.save(AdminAction.create(adminId, type, userId, request.note()));
    }

    /** 같은 사람이 여러 번 신고해도 한 명으로 센다. */
    private Map<UUID, Long> countReporters(List<MeetupReport> reports) {
        Map<Boolean, List<UUID>> targetIds = reports.stream().collect(Collectors.partitioningBy(
                report -> report.getReportedUser() != null,
                Collectors.mapping(MeetupReport::getTargetId, Collectors.toList())
        ));
        return Stream.concat(
                reportRepository.countReportersByUserIds(targetIds.get(true)).stream(),
                reportRepository.countReportersByMeetupIds(targetIds.get(false)).stream()
        ).collect(Collectors.toMap(
                ReporterCountProjection::getTargetId,
                ReporterCountProjection::getReporterCount
        ));
    }
}
