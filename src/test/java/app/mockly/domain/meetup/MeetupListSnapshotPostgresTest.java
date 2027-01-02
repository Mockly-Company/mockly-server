package app.mockly.domain.meetup;

import app.mockly.domain.meetup.dto.request.GetMeetupMarkersRequest;
import app.mockly.domain.meetup.service.LocalInterviewMeetupService;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "MAP9_PG", matches = "true")
@TestPropertySource(properties = {
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.username=postgres", "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.hibernate.ddl-auto=create-only", "spring.flyway.enabled=false",
        "spring.datasource.hikari.transaction-isolation=TRANSACTION_READ_COMMITTED"
})
@Import(MeetupListSnapshotPostgresTest.BeforeCount.class)
class MeetupListSnapshotPostgresTest extends MeetupApiTestSupport {
    @DynamicPropertySource
    static void isolatedSchema(DynamicPropertyRegistry registry) throws Exception {
        MeetupMapPostgresTest.isolatedSchema(registry);
    }

    @TestConfiguration
    static class BeforeCount {
        Runnable action;

        @Bean
        HibernatePropertiesCustomizer countInspector() {
            return properties -> properties.put("hibernate.session_factory.statement_inspector",
                    (StatementInspector) sql -> {
                        if (action != null && sql.contains("count(") && sql.contains(" from local_interview_meetup ")) {
                            Runnable once = action;
                            action = null;
                            once.run();
                        }
                        return sql;
                    });
        }
    }

    @Autowired LocalInterviewMeetupService service;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcTemplate jdbc;
    @Autowired BeforeCount beforeCount;

    @Test
    void hideBetweenPageAndCountIsVisibleOnlyOnNextSearch() throws Exception {
        for (int i = 0; i < 20; i++) {
            saveMeetup("모임 " + i);
        }
        var last = saveMeetup("숨길 모임").getId();
        var viewer = applicantUser.getId();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var criteria = objectMapper.readValue("""
                {"searchCondition":{"bounds":{"swLat":37.4,"swLng":126.75,"neLat":37.7,"neLng":127.25}},
                 "zoomLevel":12,"viewportBounds":{"swLat":37.47,"swLng":126.9,"neLat":37.58,"neLng":127.1}}
                """, GetMeetupMarkersRequest.class).criteria();
        var writer = new TransactionTemplate(transactions);
        writer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        beforeCount.action = () -> writer.executeWithoutResult(status ->
                jdbc.update("update local_interview_meetup set hidden_at = now() where id = ?", last));

        var first = service.searchMeetups(viewer, criteria);
        assertThat(beforeCount.action).isNull();
        assertThat(first.meetups()).hasSize(20);
        assertThat(first.pagination().totalElements()).isEqualTo(21);
        assertThat(service.searchMeetups(viewer, criteria).pagination().totalElements()).isEqualTo(20);
    }
}
