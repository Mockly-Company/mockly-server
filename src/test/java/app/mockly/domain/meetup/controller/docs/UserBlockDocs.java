package app.mockly.domain.meetup.controller.docs;

import app.mockly.common.ApiResponseDocs;
import com.epages.restdocs.apispec.HeaderDescriptorWithType;
import com.epages.restdocs.apispec.ResourceSnippetParameters;
import com.epages.restdocs.apispec.SimpleType;
import org.springframework.restdocs.payload.FieldDescriptor;
import org.springframework.restdocs.payload.JsonFieldType;

import java.util.List;

import static com.epages.restdocs.apispec.ResourceDocumentation.headerWithName;
import static com.epages.restdocs.apispec.ResourceDocumentation.parameterWithName;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;

public class UserBlockDocs {

    private static final String TAG = "UserBlock";

    private static final List<HeaderDescriptorWithType> REQUEST_HEADERS = List.of(
            headerWithName("Authorization").description("Bearer {accessToken}")
    );

    private static final List<FieldDescriptor> BLOCK_REQUEST_FIELDS = List.of(
            fieldWithPath("participantId").description("차단할 사람의 참여 기록 ID (UUID). 모임 상세와 신청자 목록에서 받는다.").type(SimpleType.STRING)
    );

    private static final List<FieldDescriptor> BLOCKS_RESPONSE_FIELDS = List.of(
            fieldWithPath("blocks").description("내가 차단한 사람 (최근에 차단한 순)").type(JsonFieldType.ARRAY),
            fieldWithPath("blocks[].blockId").description("차단 ID (UUID)").type(SimpleType.STRING),
            fieldWithPath("blocks[].nickname").description("차단할 때 볼 수 있던 닉네임 (볼 수 없었으면 null)").type(SimpleType.STRING).optional(),
            fieldWithPath("blocks[].meetupTitle").description("차단한 모임의 제목").type(SimpleType.STRING),
            fieldWithPath("blocks[].blockedAt").description("차단한 시각 (ISO-8601)").type(SimpleType.STRING)
    );

    public static ResourceSnippetParameters blockSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("동네면접 사용자 차단")
                .description("""
                        서로가 만든 모임이 양쪽 모두에게서 보이지 않게 됩니다. 아직 시작하지 않은 상대 모임에서 나는 취소(CANCELLED)로 빠지고, 내 모임에서 상대는 거절(REJECTED)로 바뀝니다.
                        다른 사람이 연 모임과 함께한 지난 모임은 그대로 남습니다. 이미 차단한 사람이면 그대로 성공하고, 상대에게 알리지 않습니다. 상대가 신청하거나 참여했던 내 예정된 모임은 상대에게 거절된 모임과 똑같이 보입니다.
                        """)
                .requestHeaders(REQUEST_HEADERS)
                .requestFields(BLOCK_REQUEST_FIELDS)
                .responseFields(ApiResponseDocs.noContentFields())
                .build();
    }

    public static ResourceSnippetParameters blockNotFound() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .requestFields(BLOCK_REQUEST_FIELDS)
                .responseFields(ApiResponseDocs.errorResponse("RESOURCE_NOT_FOUND"))
                .build();
    }

    public static ResourceSnippetParameters getBlocksSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("내가 차단한 사용자 목록 조회")
                .description("내가 차단한 사람을 최근에 차단한 순으로 조회합니다. 나를 차단한 사람은 알려 주지 않습니다.")
                .requestHeaders(REQUEST_HEADERS)
                .responseFields(ApiResponseDocs.withDataFields(BLOCKS_RESPONSE_FIELDS))
                .build();
    }

    public static ResourceSnippetParameters unblockSuccess() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .summary("동네면접 사용자 차단 풀기")
                .description("서로의 모임이 다시 보입니다. 취소되거나 거절된 참여는 돌아오지 않습니다.")
                .requestHeaders(REQUEST_HEADERS)
                .pathParameters(parameterWithName("blockId").description("차단 ID (UUID)"))
                .responseFields(ApiResponseDocs.noContentFields())
                .build();
    }

    public static ResourceSnippetParameters unblockNotFound() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag(TAG)
                .pathParameters(parameterWithName("blockId").description("차단 ID (UUID)"))
                .responseFields(ApiResponseDocs.errorResponse("RESOURCE_NOT_FOUND"))
                .build();
    }
}
