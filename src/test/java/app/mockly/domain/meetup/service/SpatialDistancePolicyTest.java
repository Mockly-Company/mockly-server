package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.entity.MeetupSortType;
import app.mockly.global.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpatialDistancePolicyTest {

    private final SpatialDistancePolicy policy = new SpatialDistancePolicy();

    @Test
    @DisplayName("반경 파라미터와 영역 파라미터가 동시에 들어오면 400 VALIDATION_ERROR 예외가 발생한다")
    void resolveAndValidate_bothRadiusAndBounds_throwsValidationError() {
        MeetupSearchCriteria criteria = new MeetupSearchCriteria(
                37.55, 126.92, 3000, null,
                37.50, 126.90, 37.60, 127.00,
                null, null, null, null, MeetupSortType.DISTANCE, 1, 20
        );

        assertThatThrownBy(() -> policy.resolveAndValidate(criteria))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("반경 파라미터와 영역 파라미터가 모두 비어 있으면 400 VALIDATION_ERROR 예외가 발생한다")
    void resolveAndValidate_neitherRadiusNorBounds_throwsValidationError() {
        MeetupSearchCriteria criteria = new MeetupSearchCriteria(
                null, null, null, null,
                null, null, null, null,
                null, null, null, null, null, 1, 20
        );

        assertThatThrownBy(() -> policy.resolveAndValidate(criteria))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("radiusMeters 미지정 시 기본 반경 3000m로 BoundingBox를 계산한다")
    void resolveAndValidate_defaultRadius3000() {
        MeetupSearchCriteria criteria = new MeetupSearchCriteria(
                37.5626, 126.9247, null, null,
                null, null, null, null,
                null, null, null, null, null, 1, 20
        );

        SpatialDistancePolicy.BoundingBox box = policy.resolveAndValidate(criteria);
        assertThat(box.radiusMode()).isTrue();
        assertThat(box.radiusMeters()).isEqualTo(3000);
        assertThat(box.minLat()).isLessThan(37.5626);
        assertThat(box.maxLat()).isGreaterThan(37.5626);
    }

    @ParameterizedTest
    @CsvSource({
            "37.55, 127, 3000, 37.57697, 127",
            "37.55, 127, 3000, 37.52303, 127",
            "0, 0, 1, 0.000013, 0",
            "89.5, 0, 50000, 89.78, 63",
            "-89.9, 0, 30000, -89.9, 180",
            "0, 179.999, 300, 0, -179.999",
            "0, -179.999, 300, 0, 179.999"
    })
    @DisplayName("반올림한 거리가 반경 이내인 공개점은 고위도와 날짜 변경선에서도 사전 필터를 통과한다")
    void radiusBox_containsNearbyPoint(double lat, double lng, int radius, double pointLat, double pointLng) {
        assertThat(policy.calculateDistanceMeters(lat, lng, pointLat, pointLng)).isLessThanOrEqualTo(radius);
        SpatialDistancePolicy.BoundingBox box = policy.resolveAndValidate(new MeetupSearchCriteria(
                lat, lng, radius, null, null, null, null, null,
                null, null, null, null, MeetupSortType.DISTANCE, 1, 20
        ));

        assertThat(pointLat).isBetween(box.minLat(), box.maxLat());
        assertThat(pointLng).isBetween(box.minLng(), box.maxLng());
    }

    @Test
    @DisplayName("Haversine 거리 계산은 연남동-신촌역 간 약 1.3~1.4km를 반환한다")
    void calculateDistanceMeters_returnsExpectedDistance() {
        int meters = policy.calculateDistanceMeters(37.5626, 126.9247, 37.5552, 126.9369);
        assertThat(meters).isBetween(1250, 1450);
    }

    @RepeatedTest(200)
    @DisplayName("어림한 위치는 실제 위치에서 200~400m 떨어진 점이다")
    void approximate_isBetween200And400Meters() {
        SpatialDistancePolicy.Coordinates rough = policy.approximate(37.5626, 126.9247, RandomGenerator.getDefault());

        assertThat(policy.calculateDistanceMeters(37.5626, 126.9247, rough.latitude(), rough.longitude()))
                .isBetween(200, 400);
    }

    @RepeatedTest(200)
    @DisplayName("같은 곳을 조금 다르게 골라도 전에 정한 어림한 위치를 그대로 쓸 수 있다")
    void approximate_staysValidForSamePlace() {
        SpatialDistancePolicy.Coordinates rough = policy.approximate(37.5626, 126.9247, RandomGenerator.getDefault());

        // 네 방향으로 약 48m
        for (double[] shift : new double[][]{{0.00043, 0}, {-0.00043, 0}, {0, 0.00054}, {0, -0.00054}}) {
            double latitude = 37.5626 + shift[0];
            double longitude = 126.9247 + shift[1];

            assertThat(policy.isSamePlace(37.5626, 126.9247, latitude, longitude)).isTrue();
            assertThat(policy.isApproximationOf(rough, latitude, longitude)).isTrue();
        }
    }

    @Test
    @DisplayName("어림한 위치는 날짜 변경선과 극지방에서도 올바른 좌표다")
    void approximate_staysInValidRange() {
        for (double[] point : new double[][]{{0, 180}, {0, -180}, {90, 0}, {-90, 0}}) {
            SpatialDistancePolicy.Coordinates rough = policy.approximate(point[0], point[1], RandomGenerator.getDefault());

            assertThat(rough.latitude()).isBetween(-90.0, 90.0);
            assertThat(rough.longitude()).isBetween(-180.0, 180.0);
        }
    }

    @Test
    @DisplayName("size가 최대 상한(50)을 초과하면 400 VALIDATION_ERROR 예외가 발생한다")
    void resolveAndValidate_sizeExceedsMaxPageSize_throwsValidationError() {
        MeetupSearchCriteria criteria = new MeetupSearchCriteria(
                37.5626, 126.9247, 3000, null,
                null, null, null, null,
                null, null, null, null, MeetupSortType.DISTANCE, 1, 51
        );

        assertThatThrownBy(() -> policy.resolveAndValidate(criteria))
                .isInstanceOf(BusinessException.class);
    }
}
