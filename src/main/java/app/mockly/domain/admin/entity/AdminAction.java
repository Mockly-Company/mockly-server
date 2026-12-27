package app.mockly.domain.admin.entity;

import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/** 관리자가 무엇을 왜 처리했는지 남기는 기록. 고치거나 지우지 않는다. */
@Entity
@Table(name = "admin_action")
@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AdminAction extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @Column(name = "admin_id", nullable = false)
    private UUID adminId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AdminActionType type;

    /** 처리한 신고, 모임, 사용자의 id. 무엇의 id인지는 type으로 안다. */
    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    @Column(length = 500)
    private String note;

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    public static AdminAction create(UUID adminId, AdminActionType type, UUID targetId, String note) {
        return AdminAction.builder()
                .adminId(adminId)
                .type(type)
                .targetId(targetId)
                .note(note)
                .build();
    }
}
