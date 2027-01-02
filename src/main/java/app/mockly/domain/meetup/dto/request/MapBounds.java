package app.mockly.domain.meetup.dto.request;

import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

public record MapBounds(Double swLat, Double swLng, Double neLat, Double neLng) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static MapBounds from(JsonNode node) {
        MeetupMapSearchCondition.checkFields(node, "swLat", "swLng", "neLat", "neLng");
        return new MapBounds(number(node, "swLat"), number(node, "swLng"),
                number(node, "neLat"), number(node, "neLng"));
    }

    static double number(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "좌표는 숫자여야 합니다.");
        }
        return value.doubleValue();
    }

    static void validatePoint(Double latitude, Double longitude) {
        if (latitude == null || longitude == null || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "좌표 범위가 올바르지 않습니다.");
        }
    }

    void validate() {
        validatePoint(swLat, swLng);
        validatePoint(neLat, neLng);
        if (swLat > neLat || swLng > neLng) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "지도 영역 순서가 올바르지 않습니다.");
        }
    }
}
