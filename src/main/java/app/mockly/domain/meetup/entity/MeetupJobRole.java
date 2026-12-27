package app.mockly.domain.meetup.entity;

import java.util.Arrays;
import java.util.Optional;

public enum MeetupJobRole {
    BACKEND,
    FRONTEND,
    AI_ML,
    DATA_ENGINEERING;

    public static Optional<MeetupJobRole> from(String code) {
        return Arrays.stream(values()).filter(role -> role.name().equals(code)).findFirst();
    }
}
