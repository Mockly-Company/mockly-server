package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.entity.LocationUsageRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface LocationUsageRecordRepository extends JpaRepository<LocationUsageRecord, UUID> {
}
