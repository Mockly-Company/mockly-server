package app.mockly.domain.meetup.dto.request;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.SpatialDistancePolicy;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record MeetupMapSearchCondition(Radius radius, MapBounds bounds) {
    public record Radius(Double latitude, Double longitude, Integer radiusMeters, MeetupSearchCenterType centerType) {}

    public record Filters(MeetupJobCategory jobCategory, MeetupJobRole jobRole,
                          MeetupInterviewType interviewType, MeetupExperienceLevel experienceLevel) {
        static Filters from(JsonNode node) {
            if (!node.isMissingNode()) {
                checkFields(node, "jobCategory", "jobRole", "interviewType", "experienceLevel");
            }
            return new Filters(option(node, "jobCategory", MeetupJobCategory.class, null),
                    option(node, "jobRole", MeetupJobRole.class, null),
                    option(node, "interviewType", MeetupInterviewType.class, null),
                    option(node, "experienceLevel", MeetupExperienceLevel.class, null));
        }
    }

    static MeetupMapSearchCondition from(JsonNode node) {
        checkFields(node, "radius", "bounds");
        if (node.has("radius") == node.has("bounds")) {
            throw invalid();
        }
        if (node.has("bounds")) {
            return new MeetupMapSearchCondition(null, MapBounds.from(node.get("bounds")));
        }
        JsonNode radius = node.get("radius");
        checkFields(radius, "latitude", "longitude", "radiusMeters", "centerType");
        return new MeetupMapSearchCondition(new Radius(
                MapBounds.number(radius, "latitude"), MapBounds.number(radius, "longitude"),
                integer(radius, "radiusMeters", SpatialDistancePolicy.DEFAULT_RADIUS_METERS),
                option(radius, "centerType", MeetupSearchCenterType.class, null)), null);
    }

    static void checkFields(JsonNode node, String... allowed) {
        List<String> fields = List.of(allowed);
        if (!node.isObject() || node.properties().stream().anyMatch(field -> !fields.contains(field.getKey()))) {
            throw invalid();
        }
    }

    // Jackson's default scalar coercion accepts fractional integers and enum ordinals.
    static Integer integer(JsonNode node, String field, Integer fallback) {
        JsonNode value = node.get(field);
        if (value == null) {
            return fallback;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw invalid();
        }
        return value.intValue();
    }

    static <T extends Enum<T>> T option(JsonNode node, String field, Class<T> type, T fallback) {
        JsonNode value = node.get(field);
        if (value == null) {
            return fallback;
        }
        if (!value.isTextual()) {
            throw invalid();
        }
        try {
            return Enum.valueOf(type, value.textValue());
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    static BusinessException invalid() {
        return new BusinessException(ApiStatusCode.VALIDATION_ERROR, "지도 검색 요청이 올바르지 않습니다.");
    }

    MeetupSearchCriteria criteria(Filters filters, MeetupSortType sort, int page, int size) {
        if ((radius == null) == (bounds == null) || page < 1 || size < 1
                || size > SpatialDistancePolicy.MAX_PAGE_SIZE || page > Integer.MAX_VALUE / size) {
            throw invalid();
        }
        if (filters == null) {
            filters = new Filters(null, null, null, null);
        }
        if (radius != null) {
            MapBounds.validatePoint(radius.latitude(), radius.longitude());
            int meters = radius.radiusMeters() == null ? SpatialDistancePolicy.DEFAULT_RADIUS_METERS : radius.radiusMeters();
            if (radius.centerType() == null || meters < 1 || meters > SpatialDistancePolicy.MAX_RADIUS_METERS) {
                throw invalid();
            }
            return new MeetupSearchCriteria(radius.latitude(), radius.longitude(), meters, radius.centerType(),
                    null, null, null, null, filters.jobCategory(), filters.jobRole(),
                    filters.interviewType(), filters.experienceLevel(),
                    sort == null ? MeetupSortType.DISTANCE : sort, page, size);
        }
        bounds.validate();
        if (sort == MeetupSortType.DISTANCE) {
            throw invalid();
        }
        return new MeetupSearchCriteria(null, null, null, null,
                bounds.swLat(), bounds.swLng(), bounds.neLat(), bounds.neLng(),
                filters.jobCategory(), filters.jobRole(), filters.interviewType(), filters.experienceLevel(),
                MeetupSortType.STARTS_AT, page, size);
    }
}
