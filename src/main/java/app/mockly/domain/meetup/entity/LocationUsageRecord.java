package app.mockly.domain.meetup.entity;

import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/**
 * 이용자의 위치를 언제 무엇에 썼는지 남기는 기록. 위치정보법 제16조 제2항에 따라 보존한다.
 * 같은 법 제2조 제5호는 이 기록에서 위치정보를 제외하므로 좌표는 저장하지 않는다.
 */
@Entity
@Table(
        name = "location_usage_record",
        indexes = @Index(name = "idx_location_usage_record_user", columnList = "user_id, created_at")
)
@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LocationUsageRecord extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "acquisition_route", nullable = false, length = 20)
    private LocationAcquisitionRoute acquisitionRoute;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LocationUsagePurpose purpose;

    /** 위치를 넘겨받은 곳. 지금은 아무에게도 넘기지 않아 언제나 null이다. */
    @Column(length = 100)
    private String recipient;

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    public static LocationUsageRecord create(UUID userId, LocationUsagePurpose purpose) {
        return LocationUsageRecord.builder()
                .userId(userId)
                .acquisitionRoute(LocationAcquisitionRoute.DEVICE)
                .purpose(purpose)
                .build();
    }
}
