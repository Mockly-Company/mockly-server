package app.mockly.domain.meetup.dto.response;

import app.mockly.domain.meetup.entity.UserBlock;

import java.time.Instant;
import java.util.List;

public record GetUserBlocksResponse(
        List<UserBlockItem> blocks
) {
    public record UserBlockItem(
            String blockId,
            String nickname,
            String meetupTitle,
            Instant blockedAt
    ) {
        public static UserBlockItem from(UserBlock block) {
            return new UserBlockItem(
                    block.getId().toString(),
                    block.getNickname(),
                    block.getMeetupTitle(),
                    block.getCreatedAt()
            );
        }
    }
}
