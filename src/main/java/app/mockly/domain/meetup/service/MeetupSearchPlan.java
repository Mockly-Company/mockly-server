package app.mockly.domain.meetup.service;

import jakarta.persistence.EntityManager;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.stereotype.Component;

@Component
class MeetupSearchPlan {
    private final EntityManager entityManager;
    private final boolean postgres;

    MeetupSearchPlan(EntityManager entityManager) {
        this.entityManager = entityManager;
        this.postgres = entityManager.getEntityManagerFactory().unwrap(SessionFactoryImplementor.class)
                .getJdbcServices().getDialect() instanceof PostgreSQLDialect;
    }

    boolean isPostgres() {
        return postgres;
    }

    void apply() {
        // Generic plans underestimate the number of rows in a wide map area.
        if (postgres) {
            entityManager.createNativeQuery("SET LOCAL plan_cache_mode = force_custom_plan").executeUpdate();
        }
    }
}
