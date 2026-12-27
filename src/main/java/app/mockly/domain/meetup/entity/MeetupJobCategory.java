package app.mockly.domain.meetup.entity;

import java.util.Arrays;
import java.util.Optional;

public enum MeetupJobCategory {
    DEVELOPER,
    DESIGNER,
    PRODUCT_MANAGER;

    public boolean hasJobRole() {
        return this == DEVELOPER;
    }

    public static Optional<MeetupJobCategory> from(String code) {
        return Arrays.stream(values()).filter(category -> category.name().equals(code)).findFirst();
    }
}
