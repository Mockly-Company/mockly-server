package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.entity.MeetupSortType;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.random.RandomGenerator;

@Component
public class SpatialDistancePolicy {

    public static final int DEFAULT_RADIUS_METERS = 3_000;
    public static final int MAX_RADIUS_METERS = 50_000;
    public static final int MAX_PAGE_SIZE = 50;
    private static final double EARTH_RADIUS_METERS = 6_371_000.0;
    private static final double MIN_APPROXIMATION_METERS = 200;
    private static final double MAX_APPROXIMATION_METERS = 400;
    /** 지도에서 같은 장소를 다시 골라도 좌표가 조금씩 달라진다. */
    private static final int SAME_PLACE_METERS = 50;
    /** 같은 장소의 다른 좌표에서 재도 200~400m를 벗어나지 않게 양쪽에 두는 여유 */
    private static final int APPROXIMATION_MARGIN_METERS = SAME_PLACE_METERS + 1;
    // 사전 필터에서만 부동소수점 경계 오차를 흡수한다.
    private static final double BBOX_MARGIN_METERS = 0.001;

    public record BoundingBox(
            double minLat,
            double maxLat,
            double minLng,
            double maxLng,
            boolean radiusMode,
            Double originLat,
            Double originLng,
            Integer radiusMeters,
            Double cosOriginLat,
            Double maxHaversineH
    ) {
    }

    public record Coordinates(double latitude, double longitude) {
    }

    /** 실제 위치에서 200~400m 떨어진 점을 고른다. 같은 장소의 다른 좌표에서도 이 점을 다시 쓸 수 있다. */
    public Coordinates approximate(double latitude, double longitude, RandomGenerator random) {
        double bearing = random.nextDouble(2 * Math.PI);
        double meters = random.nextDouble(
                MIN_APPROXIMATION_METERS + APPROXIMATION_MARGIN_METERS,
                MAX_APPROXIMATION_METERS - APPROXIMATION_MARGIN_METERS
        );
        double angle = meters / EARTH_RADIUS_METERS;
        double lat = Math.toRadians(latitude);
        double sinTargetLat = Math.sin(lat) * Math.cos(angle) + Math.cos(lat) * Math.sin(angle) * Math.cos(bearing);
        double targetLat = Math.asin(Math.clamp(sinTargetLat, -1.0, 1.0));
        double lngDelta = Math.atan2(
                Math.sin(bearing) * Math.sin(angle) * Math.cos(lat),
                Math.cos(angle) - Math.sin(lat) * sinTargetLat
        );
        return new Coordinates(
                Math.toDegrees(targetLat),
                Math.IEEEremainder(longitude + Math.toDegrees(lngDelta), 360.0)
        );
    }

    public boolean isApproximationOf(Coordinates approximate, double latitude, double longitude) {
        int meters = calculateDistanceMeters(latitude, longitude, approximate.latitude(), approximate.longitude());
        return meters >= MIN_APPROXIMATION_METERS && meters <= MAX_APPROXIMATION_METERS;
    }

    public boolean isSamePlace(double lat1, double lng1, double lat2, double lng2) {
        return calculateDistanceMeters(lat1, lng1, lat2, lng2) <= SAME_PLACE_METERS;
    }

    public BoundingBox resolveAndValidate(MeetupSearchCriteria criteria) {
        if (criteria.page() < 1) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "page는 1 이상이어야 합니다.");
        }
        if (criteria.size() < 1 || criteria.size() > MAX_PAGE_SIZE) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "size는 1 이상 " + MAX_PAGE_SIZE + " 이하여야 합니다.");
        }
        if (criteria.page() > Integer.MAX_VALUE / criteria.size()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "page가 너무 큽니다.");
        }

        boolean hasAnyRadius = criteria.latitude() != null
                || criteria.longitude() != null
                || criteria.radiusMeters() != null;
        boolean hasFullRadius = criteria.latitude() != null && criteria.longitude() != null;

        boolean hasAnyBounds = criteria.swLat() != null
                || criteria.swLng() != null
                || criteria.neLat() != null
                || criteria.neLng() != null;
        boolean hasFullBounds = criteria.swLat() != null
                && criteria.swLng() != null
                && criteria.neLat() != null
                && criteria.neLng() != null;

        if ((hasAnyRadius && hasAnyBounds) || (!hasAnyRadius && !hasAnyBounds)) {
            throw new BusinessException(
                    ApiStatusCode.VALIDATION_ERROR,
                    "반경 검색(latitude, longitude)과 지도 영역 검색(swLat, swLng, neLat, neLng) 중 하나만 전달해야 합니다."
            );
        }

        if (hasAnyRadius) {
            if (!hasFullRadius) {
                throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "반경 검색에는 latitude와 longitude가 모두 필요합니다.");
            }
            validateCoordinate(criteria.latitude(), criteria.longitude());
            int radius = criteria.radiusMeters() != null ? criteria.radiusMeters() : DEFAULT_RADIUS_METERS;
            if (radius < 1 || radius > MAX_RADIUS_METERS) {
                throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "radiusMeters는 1~50000 범위여야 합니다.");
            }

            double originLatRad = Math.toRadians(criteria.latitude());
            double actualCosOriginLat = Math.cos(originLatRad);
            // calculateDistanceMeters rounds half-up (Math.round), so distance <= radius iff exactMeters < radius + 0.5
            double angularRadius = (radius + 0.5) / EARTH_RADIUS_METERS;
            double maxHalfAngleSin = Math.sin(angularRadius / 2.0);
            double maxHaversineH = maxHalfAngleSin * maxHalfAngleSin;

            double boxAngle = angularRadius + BBOX_MARGIN_METERS / EARTH_RADIUS_METERS;
            double latDelta = Math.toDegrees(boxAngle);
            // 극점을 포함하거나 날짜 변경선에서 경도 구간이 갈라지면 단일 BETWEEN 대신 전체 경도를 후보로 둔다.
            double minLng = -180.0;
            double maxLng = 180.0;
            if (Math.abs(criteria.latitude()) + latDelta < 90.0) {
                double lngDelta = Math.toDegrees(Math.asin(Math.min(1.0, Math.sin(boxAngle) / actualCosOriginLat)));
                if (Math.abs(criteria.longitude()) + lngDelta < 180.0) {
                    minLng = criteria.longitude() - lngDelta;
                    maxLng = criteria.longitude() + lngDelta;
                }
            }

            return new BoundingBox(
                    Math.max(-90.0, criteria.latitude() - latDelta),
                    Math.min(90.0, criteria.latitude() + latDelta),
                    minLng,
                    maxLng,
                    true,
                    criteria.latitude(),
                    criteria.longitude(),
                    radius,
                    actualCosOriginLat,
                    maxHaversineH
            );
        }

        if (!hasFullBounds) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "영역 검색에는 swLat, swLng, neLat, neLng가 모두 필요합니다.");
        }
        if (criteria.sort() == MeetupSortType.DISTANCE) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "영역 검색은 거리순(DISTANCE)으로 정렬할 수 없습니다.");
        }
        validateCoordinate(criteria.swLat(), criteria.swLng());
        validateCoordinate(criteria.neLat(), criteria.neLng());
        if (criteria.swLat() > criteria.neLat() || criteria.swLng() > criteria.neLng()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "지도 남서쪽 좌표는 북동쪽 좌표보다 작거나 같아야 합니다.");
        }

        return new BoundingBox(
                criteria.swLat(),
                criteria.neLat(),
                criteria.swLng(),
                criteria.neLng(),
                false,
                null,
                null,
                null,
                null,
                null
        );
    }

    public int calculateDistanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double sinLat = Math.sin(dLat / 2.0);
        double sinLng = Math.sin(dLng / 2.0);
        double h = sinLat * sinLat
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * sinLng * sinLng;
        double c = 2.0 * Math.asin(Math.min(1.0, Math.sqrt(h)));
        return (int) Math.round(EARTH_RADIUS_METERS * c);
    }

    public void validateCoordinate(double latitude, double longitude) {
        // NaN은 어느 쪽과 견줘도 거짓이라, 벗어났는지가 아니라 범위 안인지를 확인한다.
        if (!(Math.abs(latitude) <= 90.0 && Math.abs(longitude) <= 180.0)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "유효하지 않은 위도 또는 경도 값입니다.");
        }
    }
}
