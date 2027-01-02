package app.mockly.domain.meetup.controller.docs;

import app.mockly.common.ApiResponseDocs;
import com.epages.restdocs.apispec.ResourceSnippetParameters;
import com.epages.restdocs.apispec.ResourceSnippetParametersBuilder;
import org.springframework.restdocs.payload.FieldDescriptor;

import java.util.ArrayList;
import java.util.List;

import static com.epages.restdocs.apispec.ResourceDocumentation.headerWithName;
import static org.springframework.restdocs.payload.JsonFieldType.*;
import static org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath;

public class MeetupMapDocs {

    private static ResourceSnippetParametersBuilder success() {
        return ResourceSnippetParameters.builder()
                .privateResource(true)
                .tag("LocalInterviewMeetup")
                .requestHeaders(headerWithName("Authorization").description("Bearer {accessToken}"))
                .responseHeaders(headerWithName("Cache-Control").description("private, no-store"));
    }

    private static List<FieldDescriptor> searchFields() {
        List<FieldDescriptor> fields = new ArrayList<>(List.of(
                fieldWithPath("searchCondition").type(OBJECT).description("마지막 검색 범위. radius 또는 bounds 중 정확히 하나 필수"),
                fieldWithPath("searchCondition.radius").type(OBJECT).optional().description("반경 검색. 위도, 경도, 중심 출처 필수"),
                fieldWithPath("searchCondition.radius.latitude").type(NUMBER).optional().description("중심 위도 (-90~90)"),
                fieldWithPath("searchCondition.radius.longitude").type(NUMBER).optional().description("중심 경도 (-180~180)"),
                fieldWithPath("searchCondition.radius.radiusMeters").type(NUMBER).optional().description("반경 (정수 1~50000m, 기본 3000)"),
                fieldWithPath("searchCondition.radius.centerType").type(STRING).optional().description("DEVICE(기기 위치, 이용 기록 남김) | REGION(선택 지역)"),
                fieldWithPath("searchCondition.bounds").type(OBJECT).optional().description("영역 검색. 네 좌표 필수, 남서 좌표는 북동 좌표 이하"),
                fieldWithPath("filters").type(OBJECT).optional().description("항목별 단일 값, 항목 간 AND. 생략 시 전체"),
                fieldWithPath("filters.jobCategory").type(STRING).optional().description("직군 (DEVELOPER | DESIGNER | PRODUCT_MANAGER)"),
                fieldWithPath("filters.jobRole").type(STRING).optional().description("직무 (BACKEND | FRONTEND | AI_ML | DATA_ENGINEERING)"),
                fieldWithPath("filters.interviewType").type(STRING).optional().description("면접 유형 (TECHNICAL | CULTURE_FIT | PORTFOLIO)"),
                fieldWithPath("filters.experienceLevel").type(STRING).optional().description("경력 (ENTRY | JUNIOR | MID | SENIOR)")
        ));
        fields.addAll(coordinates("searchCondition.bounds").stream().map(FieldDescriptor::optional).toList());
        return fields;
    }

    private static List<FieldDescriptor> coordinates(String path) {
        return List.of(
                fieldWithPath(path + ".swLat").type(NUMBER).description("남서쪽 위도 (-90~90)"),
                fieldWithPath(path + ".swLng").type(NUMBER).description("남서쪽 경도 (-180~180)"),
                fieldWithPath(path + ".neLat").type(NUMBER).description("북동쪽 위도 (-90~90)"),
                fieldWithPath(path + ".neLng").type(NUMBER).description("북동쪽 경도 (-180~180)")
        );
    }

    public static ResourceSnippetParameters markers() {
        List<FieldDescriptor> fields = searchFields();
        fields.add(fieldWithPath("zoomLevel").type(NUMBER).description("현재 지도 줌 (정수 0~22)"));
        fields.add(fieldWithPath("viewportBounds").type(OBJECT).description("현재 표시 영역. 남서 좌표는 북동 좌표 이하. 검색 범위와 독립"));
        fields.addAll(coordinates("viewportBounds"));
        return success()
                .summary("동네면접 지도 마커 조회")
                .description("""
                        목록 정렬과 페이지에 관계없이 마지막 검색 범위 전체를 공개 근사좌표로 표시합니다.
                        개별 핀과 묶음 합계는 최대 1000개이며 모임을 임의로 제외하지 않습니다.
                        묶음이 있으면 정수 줌 변경 시 재조회합니다. 검색 범위 누락·중복, 좌표 또는 줌 오류는 400 VALIDATION_ERROR입니다.
                        """)
                .requestFields(fields)
                .responseFields(ApiResponseDocs.withDataFields(List.of(
                        fieldWithPath("totalElements").type(NUMBER).description("전체 모임 수 (개별 핀 수 + 묶음별 모임 수 합)"),
                        fieldWithPath("viewportDependent").type(BOOLEAN).description("같은 줌에서도 표시 영역 변경 시 재조회할지 여부"),
                        fieldWithPath("markers").type(ARRAY).description("개별 핀 목록. 없으면 빈 배열"),
                        fieldWithPath("markers[].meetupId").type(STRING).description("모임 ID (UUID)"),
                        fieldWithPath("markers[].latitude").type(NUMBER).description("공개 근사 위도"),
                        fieldWithPath("markers[].longitude").type(NUMBER).description("공개 근사 경도"),
                        fieldWithPath("markers[].currentParticipants").type(NUMBER).description("현재 승인된 참여 인원"),
                        fieldWithPath("markers[].maxParticipants").type(NUMBER).description("모임 정원"),
                        fieldWithPath("clusters").type(ARRAY).description("묶음 목록. 없으면 빈 배열"),
                        fieldWithPath("clusters[].clusterId").type(STRING).description("격자 영역 ID. 파싱하지 않고 선택 조회에 그대로 전달"),
                        fieldWithPath("clusters[].latitude").type(NUMBER).description("대표 모임의 공개 근사 위도"),
                        fieldWithPath("clusters[].longitude").type(NUMBER).description("대표 모임의 공개 근사 경도"),
                        fieldWithPath("clusters[].meetupCount").type(NUMBER).description("묶음에 포함된 모임 수 (2 이상)")
                )))
                .build();
    }

    public static ResourceSnippetParameters clusterSearch() {
        List<FieldDescriptor> fields = searchFields();
        fields.addAll(List.of(
                fieldWithPath("clusterIds").type(ARRAY).description("선택한 격자 ID 문자열 배열. 상위·하위 격자 동시 선택 불가"),
                fieldWithPath("meetupIds").type(ARRAY).description("선택한 개별 모임 ID 배열 (UUID 문자열)"),
                fieldWithPath("sort").type(STRING).optional().description("반경은 DISTANCE(기본) 또는 STARTS_AT, 영역은 STARTS_AT만 허용"),
                fieldWithPath("page").type(NUMBER).optional().description("페이지 번호 (1 이상, 기본 1)"),
                fieldWithPath("size").type(NUMBER).optional().description("페이지 크기 (1~50, 기본 20)")
        ));
        return success()
                .summary("동네면접 지도 선택 목록 조회")
                .description("""
                        같은 마커 응답에서 선택한 격자와 개별 모임의 합집합에 원래 검색 범위·필터와 현재 노출 조건을 적용합니다.
                        모임 ID 기준으로 중복을 제거하며 페이지 정보는 선택 결과 기준입니다. 결과가 모두 사라져도 200과 빈 목록을 반환합니다.
                        두 배열 모두 필수이며 미사용 배열은 []입니다. 중복 제거 전 합계가 1~1000개가 아니거나
                        잘못된 ID, 검색 조건 또는 영역 거리순을 전달하면 400 VALIDATION_ERROR입니다.
                        """)
                .requestFields(fields)
                .responseFields(LocalInterviewMeetupDocs.searchSuccess().getResponseFields())
                .build();
    }

    public static ResourceSnippetParameters validationError() {
        return LocalInterviewMeetupDocs.searchValidationError();
    }
}
