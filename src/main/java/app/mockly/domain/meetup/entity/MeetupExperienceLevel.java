package app.mockly.domain.meetup.entity;

public enum MeetupExperienceLevel {
    ENTRY,
    JUNIOR,
    MID,
    SENIOR;

    public static MeetupExperienceLevel fromExperienceYears(int years) {
        if (years <= 0) {
            return ENTRY;
        }
        if (years <= 2) {
            return JUNIOR;
        }
        if (years <= 5) {
            return MID;
        }
        return SENIOR;
    }
}
