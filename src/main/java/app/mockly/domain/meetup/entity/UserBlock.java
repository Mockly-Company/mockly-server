package app.mockly.domain.meetup.entity;

import app.mockly.domain.auth.entity.User;
import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/** 동네면접에서 만난 사람의 차단. 누가 했든 두 사람 모두에게 같은 효과가 있다. */
@Entity
@Table(
        name = "user_block",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_block", columnNames = {"blocker_id", "blocked_id"})
        },
        indexes = {
                @Index(name = "idx_user_block_blocked", columnList = "blocked_id, blocker_id")
        }
)
@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserBlock extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id", nullable = false)
    private User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", nullable = false)
    private User blocked;

    /** 차단할 때 볼 수 있던 이름. 볼 수 없었으면 null */
    @Column(name = "nickname")
    private String nickname;

    /** 차단한 곳. 이름이 없어도 누구인지 떠올릴 수 있게 남긴다. */
    @Column(name = "meetup_title", nullable = false, length = 100)
    private String meetupTitle;

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    public static UserBlock create(User blocker, User blocked, String nickname, String meetupTitle) {
        return UserBlock.builder()
                .blocker(blocker)
                .blocked(blocked)
                .nickname(nickname)
                .meetupTitle(meetupTitle)
                .build();
    }
}
