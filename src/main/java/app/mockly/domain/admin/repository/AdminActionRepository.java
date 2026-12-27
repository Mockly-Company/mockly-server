package app.mockly.domain.admin.repository;

import app.mockly.domain.admin.entity.AdminAction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AdminActionRepository extends JpaRepository<AdminAction, UUID> {
}
