package app.mockly.domain.admin.controller.docs;

import app.mockly.common.ApiResponseDocs;
import com.epages.restdocs.apispec.HeaderDescriptorWithType;
import com.epages.restdocs.apispec.ParameterDescriptorWithType;
import com.epages.restdocs.apispec.ResourceSnippetParameters;
import com.epages.restdocs.apispec.SimpleType;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.restdocs.payload.JsonFieldType;

import java.util.List;

import static com.epages.restdocs.apispec.ResourceDocumentation.headerWithName;
import static com.epages.restdocs.apispec.ResourceDocumentation.parameterWithName;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;

public class AdminDocs {

    private static final String TAG = "Admin";

    private static final List<HeaderDescriptorWithType> REQUEST_HEADERS = List.of(
            headerWithName("Authorization").description("Bearer {accessToken}. users.role이 ADMIN인 계정만 쓸 수 있다.")
    );

    private static final List<ParameterDescriptorWithType> REPORTS_QUERY_PARAMETERS = List.of(
            parameterWithName("status").description("처리 상태 (RECEIVED | RESOLVED | DISMISSED). 생략하면 전체").type(SimpleType.STRING).optional(),
            parameterWithName("page").description("페이지 번호 (1부터, 기본값 1)").type(SimpleType.NUMBER).optional(),
            parameterWithName("size").description("페이지 크기 (기본값 20, 최대 100)").type(SimpleType.NUMBER).optional()
    );

    private static final List<FieldDescriptor> REPORTS_RESPONSE_FIELDS = List.of(
            fieldWithPath("reports").description("신고 (오래된 순)").type(JsonFieldType.ARRAY),
            fieldWithPath("reports[].reportId").description("신고 ID (UUID)").type(SimpleType.STRING),
            fieldWithPath("reports[].status").description("처리 상태 (RECEIVED | RESOLVED | DISMISSED)").type(SimpleType.STRING),
            fieldWithPath("reports[].reason").description("사유 (SPAM | HARASSMENT | SEXUAL | SCAM | SAFETY | OTHER)").type(SimpleType.STRING),
            fieldWithPath("reports[].detail").description("신고한 사람이 적은 설명").type(SimpleType.STRING).optional(),
            fieldWithPath("reports[].reportedAt").description("신고한 시각 (ISO-8601)").type(SimpleType.STRING),
            fieldWithPath("reports[].reporterUserId").description("신고한 사람 (UUID)").type(SimpleType.STRING),
            fieldWithPath("reports[].reporterCount").description("같은 대상을 신고한 사람 수. 사람은 모든 모임을 합쳐서 센다.").type(SimpleType.NUMBER),
            fieldWithPath("reports[].meetup").description("신고된 곳").type(JsonFieldType.OBJECT),
            fieldWithPath("reports[].meetup.meetupId").description("모임 ID (UUID)").type(SimpleType.STRING),
            fieldWithPath("reports[].meetup.title").description("모임 제목").type(SimpleType.STRING),
            fieldWithPath("reports[].meetup.description").description("모임 소개").type(SimpleType.STRING),
            fieldWithPath("reports[].meetup.hostUserId").description("방장 (UUID)").type(SimpleType.STRING),
            fieldWithPath("reports[].meetup.isHidden").description("관리자가 숨긴 모임인지").type(SimpleType.BOOLEAN),
            fieldWithPath("reports[].meetup.isCancelled").description("방장이 취소한 모임인지").type(SimpleType.BOOLEAN),
            fieldWithPath("reports[].reportedUser").description("신고된 사람. 모임 자체를 신고했으면 null").type(JsonFieldType.OBJECT).optional(),
            fieldWithPath("reports[].reportedUser.userId").description("신고된 사람 (UUID)").type(SimpleType.STRING),
            fieldWithPath("reports[].reportedUser.nickname").description("신고된 때의 닉네임").type(SimpleType.STRING),
            fieldWithPath("reports[].reportedUser.message").description("신고된 때의 신청 메시지").type(SimpleType.STRING).optional(),
            fieldWithPath("reports[].reportedUser.isSuspended").description("동네면접 이용이 정지된 사람인지").type(SimpleType.BOOLEAN),
            fieldWithPath("pagination.page").description("현재 페이지 번호 (1-based)").type(SimpleType.NUMBER),
            fieldWithPath("pagination.size").description("페이지 크기").type(SimpleType.NUMBER),
            fieldWithPath("pagination.totalElements").description("전체 신고 수").type(SimpleType.NUMBER),
            fieldWithPath("pagination.totalPages").description("전체 페이지 수").type(SimpleType.NUMBER),
            fieldWithPath("pagination.isFirst").description("첫 페이지 여부").type(SimpleType.BOOLEAN),
            fieldWithPath("pagination.isLast").description("마지막 페이지 여부").type(SimpleType.BOOLEAN)
    );

    private static final FieldDescriptor NOTE_FIELD =
            fieldWithPath("note").description("처리한 이유 (선택, 최대 500자). 처리 기록에 남는다.").type(SimpleType.STRING).optional();

    public static ResourceSnippetParameters reportsSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("신고 목록 조회 (관리자 전용)")
                .description("동네면접 신고를 오래된 순으로 조회합니다.")
                .requestHeaders(REQUEST_HEADERS)
                .queryParameters(REPORTS_QUERY_PARAMETERS)
                .responseFields(ApiResponseDocs.withDataFields(REPORTS_RESPONSE_FIELDS))
                .build();
    }

    public static ResourceSnippetParameters reportsForbidden() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .responseFields(ApiResponseDocs.errorResponse("FORBIDDEN"))
                .build();
    }

    public static ResourceSnippetParameters updateReportSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("신고 처리 결과 기록 (관리자 전용)")
                .description("신고의 처리 상태를 바꿉니다. 모임을 숨기거나 사람을 정지하지는 않습니다. RECEIVED로 되돌릴 수도 있습니다.")
                .requestHeaders(REQUEST_HEADERS)
                .pathParameters(parameterWithName("reportId").description("신고 ID (UUID)"))
                .requestFields(
                        fieldWithPath("status").description("처리 상태 (RECEIVED | RESOLVED | DISMISSED)").type(SimpleType.STRING),
                        NOTE_FIELD)
                .responseFields(ApiResponseDocs.noContentFields())
                .build();
    }

    public static ResourceSnippetParameters updateMeetupSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("모임 숨기기와 되돌리기 (관리자 전용)")
                .description("숨긴 모임은 검색에서 빠지고, 신청하거나 참여한 적이 없는 사람에게는 상세가 404입니다. 방장과 신청하거나 참여한 사람에게는 isCancelled=true로 보입니다.")
                .requestHeaders(REQUEST_HEADERS)
                .pathParameters(parameterWithName("meetupId").description("모임 ID (UUID)"))
                .requestFields(
                        fieldWithPath("hidden").description("true면 숨기고 false면 되돌린다.").type(SimpleType.BOOLEAN),
                        NOTE_FIELD)
                .responseFields(ApiResponseDocs.noContentFields())
                .build();
    }

    public static ResourceSnippetParameters updateUserSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("동네면접 이용 정지와 풀기 (관리자 전용)")
                .description("정지하면 동네면접 API가 403 LOCAL_INTERVIEW_SUSPENDED로 막히고, 그 사람이 연 예정된 모임과 예정된 참여가 취소됩니다. AI 면접은 막지 않습니다. 풀어도 취소된 것은 돌아오지 않습니다.")
                .requestHeaders(REQUEST_HEADERS)
                .pathParameters(parameterWithName("userId").description("사용자 ID (UUID)"))
                .requestFields(
                        fieldWithPath("localInterviewSuspended").description("true면 정지하고 false면 푼다.").type(SimpleType.BOOLEAN),
                        NOTE_FIELD)
                .responseFields(ApiResponseDocs.noContentFields())
                .build();
    }
}
