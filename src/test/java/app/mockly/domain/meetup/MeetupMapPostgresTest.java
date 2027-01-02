package app.mockly.domain.meetup;

import app.mockly.domain.meetup.dto.request.GetMeetupMarkersRequest;
import app.mockly.domain.meetup.dto.request.MapBounds;
import app.mockly.domain.meetup.dto.request.MeetupMapSearchCondition;
import app.mockly.domain.meetup.dto.request.SearchMeetupClustersRequest;
import app.mockly.domain.meetup.dto.response.GetLocalInterviewMeetupsResponse.MeetupListItem;
import app.mockly.domain.meetup.dto.response.GetLocalInterviewMeetupsResponse.Pagination;
import app.mockly.domain.meetup.service.MapTile;
import app.mockly.domain.meetup.service.MeetupMapService;
import app.mockly.domain.meetup.service.LocalInterviewMeetupService;
import org.springframework.test.context.transaction.TestTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.time.Instant;
import app.mockly.domain.meetup.service.MeetupGridPolicy;
import app.mockly.domain.meetup.service.SpatialDistancePolicy;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import static org.assertj.core.api.Assertions.assertThat;

// Only run against a disposable local container, never a shared schema.
@EnabledIfEnvironmentVariable(named = "MAP9_PG", matches = "true")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/map9",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.username=postgres", "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.hibernate.ddl-auto=create-only", "spring.flyway.enabled=false", "spring.jpa.show-sql=false",
        "spring.datasource.hikari.transaction-isolation=TRANSACTION_REPEATABLE_READ"
})
class MeetupMapPostgresTest extends MeetupApiTestSupport {
    @org.springframework.test.context.DynamicPropertySource
    static void isolatedSchema(org.springframework.test.context.DynamicPropertyRegistry registry) throws Exception {
        String schema = "map9_" + java.util.UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:postgresql://127.0.0.1:55439/map9";
        try (var conn = java.sql.DriverManager.getConnection(url,"postgres","");
             var statement = conn.createStatement()) {
            statement.execute("create schema " + schema);
        }
        registry.add("spring.datasource.url", () -> url + "?currentSchema=" + schema);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired MeetupMapService service;
    @Autowired LocalInterviewMeetupService lists;

    @Test
    void searchPlanIsLocalToTheTransaction() throws Exception {
        var request = objectMapper.readValue("""
                {"searchCondition":{"bounds":{"swLat":37.4,"swLng":126.75,"neLat":37.7,"neLng":127.25}},
                 "zoomLevel":12,"viewportBounds":{"swLat":37.47,"swLng":126.9,"neLat":37.58,"neLng":127.1}}
                """, GetMeetupMarkersRequest.class);
        var viewer = applicantUser.getId();
        var pid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
        TestTransaction.end(); // Discard setup data before committing an empty search.
        for (boolean marker : new boolean[]{false, true}) {
            for (boolean commit : new boolean[]{true, false}) {
                TestTransaction.start();
                assertThat(jdbc.queryForObject("show plan_cache_mode", String.class)).isEqualTo("auto");
                if (marker) {
                    service.markers(viewer, request);
                } else {
                    lists.searchMeetups(viewer, request.criteria());
                }
                assertThat(jdbc.queryForObject("show plan_cache_mode", String.class)).isEqualTo("force_custom_plan");
                if (commit) TestTransaction.flagForCommit();
                TestTransaction.end();
                assertThat(jdbc.queryForObject("select pg_backend_pid()", Integer.class)).isEqualTo(pid);
                assertThat(jdbc.queryForObject("show plan_cache_mode", String.class)).isEqualTo("auto");
            }
        }
    }
    @Autowired app.mockly.domain.meetup.repository.UserBlockRepository blocks;
    @Autowired MeetupGridPolicy grid;
    @Autowired SpatialDistancePolicy spatial;
    @MockitoSpyBean NamedParameterJdbcTemplate named;
    @MockitoSpyBean
    app.mockly.domain.meetup.repository.MeetupMapRepository maps;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "22, 83.496878553", "22, 83.496878554", "22, 83.496878555"
    })
    void highZoomBoundaryClusterCanBeSelected(int zoom, double latitude) throws Exception {
        verifyBoundarySelection(zoom, latitude, null);
    }

    @Test
    void boundaryClusterCanBeSelected() throws Exception {
        var tile = new MapTile(4,8,1);
        verifyBoundarySelection(2, tile.north(), tile.id());
    }

    private void verifyBoundarySelection(int zoom, double latitude, String expectedId) throws Exception {
        userRepository.flush();
        var sample = saveMeetup("경계");
        jdbc.update("update local_interview_meetup set approximate_latitude=?, approximate_longitude=10 where id=?",
                latitude,sample.getId());
        jdbc.execute("""
                insert into local_interview_meetup
                select (jsonb_populate_record(null::local_interview_meetup,
                    to_jsonb(m) || jsonb_build_object('id',gen_random_uuid()))).*
                from local_interview_meetup m cross join generate_series(1,500)
                """);
        var request = objectMapper.readValue("""
                {"searchCondition":{"bounds":{"swLat":80,"swLng":9,"neLat":85,"neLng":11}},
                 "zoomLevel":%d,"viewportBounds":{"swLat":80,"swLng":9,"neLat":85,"neLng":11}}
                """.formatted(zoom), GetMeetupMarkersRequest.class);
        var cluster = service.markers(applicantUser.getId(),request).clusters().getFirst();
        assertThat(cluster.meetupCount()).isEqualTo(501);
        if (expectedId != null) assertThat(cluster.clusterId()).isEqualTo(expectedId);
        var selection = new app.mockly.domain.meetup.dto.request.SearchMeetupClustersRequest(
                request.searchCondition(),request.filters(),java.util.List.of(cluster.clusterId()),
                java.util.List.of(),null,1,20);
        assertThat(service.clusterSearch(applicantUser.getId(),selection).pagination().totalElements()).isEqualTo(501);
    }

    @Test
    void maximumTileSelectionCountsAndPagesWithoutDuplicates() {
        var start = Instant.now().plusSeconds(86400);
        var first = saveMeetup(hostUser, "first", 37.55, 126.9, start, 4);
        var origin = MapTile.at(first.getApproximateLatitude(), first.getApproximateLongitude(), 20);
        var tiles = IntStream.range(0, 1000)
                .mapToObj(i -> new MapTile(origin.level(), origin.x() + i, origin.y())).toList();
        var ids = tiles.stream().map(MapTile::id).toList();
        var expected = new ArrayList<String>();
        expected.add(first.getId().toString());
        for (int i = 1; i <= 20; i++) {
            var tile = tiles.get(i * 999 / 20);
            expected.add(saveMeetup(hostUser, "selected " + i, 37.55, (tile.west() + tile.east()) / 2,
                    start.plusSeconds(i), 4).getId().toString());
        }
        // Inside search bounds, but on the excluded east edge of the last tile.
        saveMeetup(hostUser, "outside", 37.55, tiles.getLast().east(), start, 4);

        var condition = new MeetupMapSearchCondition(null, new MapBounds(37.5, 126.8, 37.6, 127.3));
        var viewer = applicantUser.getId();
        var page1 = service.clusterSearch(viewer, new SearchMeetupClustersRequest(
                condition, null, ids, List.of(), null, 1, 20));
        var page2 = service.clusterSearch(viewer, new SearchMeetupClustersRequest(
                condition, null, ids, List.of(), null, 2, 20));
        assertThat(page1.pagination()).isEqualTo(new Pagination(1, 20, 21, 2, true));
        assertThat(page2.pagination()).isEqualTo(new Pagination(2, 20, 21, 2, false));
        assertThat(page1.meetups()).extracting(MeetupListItem::meetupId).containsExactlyElementsOf(expected.subList(0, 20));
        assertThat(page2.meetups()).extracting(MeetupListItem::meetupId).containsExactly(expected.getLast());

        // Replace an empty tile with an explicit ID already covered by the first tile.
        var mixed = new ArrayList<>(ids);
        mixed.remove(1);
        assertThat(service.clusterSearch(viewer, new SearchMeetupClustersRequest(
                condition, null, mixed, List.of(first.getId()), null, 1, 20))).isEqualTo(page1);
    }

    @Test
    void benchmark() throws Exception {
        assertThat(jdbc.queryForObject("show transaction_isolation",String.class)).isEqualTo("repeatable read");
        jdbc.execute("set local statement_timeout='4s'");
        userRepository.flush();
        jdbc.execute("create index if not exists idx_meetup_approximate_lat_lng on local_interview_meetup(approximate_latitude, approximate_longitude)");
        jdbc.execute("create index if not exists idx_meetup_starts_at on local_interview_meetup(starts_at)");
        jdbc.execute("""
                insert into local_interview_meetup(id,host_user_id,title,description,job_category,job_role,
                    interview_type,experience_level,location_status,meeting_type,place_name,address_label,
                    latitude,longitude,approximate_latitude,approximate_longitude,starts_at,ends_at,
                    recruit_deadline,current_participants,max_participants,created_at,updated_at)
                select md5(i::text)::uuid, '%s','test','test','DEVELOPER','BACKEND','TECHNICAL','JUNIOR',
                    'PLACE_CONFIRMED','OFFLINE','test','test',0,0,
                    case when i<=50000 then 37.55 else 35+(i%%250)*0.01 end,
                    case when i<=50000 then 126.92 else 127+(i/250)*0.005 end,
                    now()+interval '1 day',now()+interval '2 days',now(),1,4,now(),now()
                from generate_series(1,100000) i
                """.formatted(hostUser.getId()));
        jdbc.execute("analyze local_interview_meetup");
        measure(35.05,127,128.1,125);
        measure(38,126,126.95,50000);
        measure(38,126,130,100000);
        var nearby = objectMapper.readValue("""
                {"searchCondition":{"radius":{"latitude":37.55,"longitude":126.92,"centerType":"REGION"}},
                 "filters":{"jobCategory":"DEVELOPER","jobRole":"BACKEND","interviewType":"TECHNICAL","experienceLevel":"JUNIOR"},
                 "zoomLevel":12,"viewportBounds":{"swLat":37,"swLng":126,"neLat":38,"neLng":127}}
                """, GetMeetupMarkersRequest.class);
        assertThat(service.markers(applicantUser.getId(), nearby).totalElements()).isEqualTo(50000);
        jdbc.update("update local_interview_meetup set host_user_id=? where approximate_longitude=126.92",
                thirdUser.getId());
        var applied = saveMeetup("신청 이력");
        savePending(applied, applicantUser);
        blocks.saveAndFlush(app.mockly.domain.meetup.entity.UserBlock.create(hostUser,applicantUser,null,"test"));
        saveMeetup("차단");
        assertThat(service.markers(applicantUser.getId(), nearby).totalElements()).isEqualTo(50001);
        blocks.saveAndFlush(app.mockly.domain.meetup.entity.UserBlock.create(applicantUser,hostUser,null,"test"));
        assertThat(service.markers(applicantUser.getId(), nearby).totalElements()).isEqualTo(50000);
    }

    private void measure(double north,double west,double east,int count) throws Exception {
        var request = objectMapper.readValue("""
                {"searchCondition":{"bounds":{"swLat":35,"swLng":%s,"neLat":%s,"neLng":%s}},
                 "zoomLevel":12,"viewportBounds":{"swLat":37,"swLng":126,"neLat":38,"neLng":127}}
                """.formatted(west,north,east), GetMeetupMarkersRequest.class);
        long[] times = new long[20];
        long[] base = new long[times.length];
        var criteria = request.criteria();
        var box = spatial.resolveAndValidate(criteria);
        new NamedParameterJdbcTemplate(jdbc).queryForList("""
                explain (analyze,buffers) select count(*) from local_interview_meetup m
                where starts_at>now() and hidden_at is null and cancelled_at is null
                and approximate_latitude between 35 and :n and approximate_longitude between :w and :e
                and not exists (select 1 from user_block b
                    where (b.blocker_id=:v and b.blocked_id=m.host_user_id)
                       or (b.blocked_id=:v and b.blocker_id=m.host_user_id and not exists
                            (select 1 from local_interview_meetup_participant p where p.meetup_id=m.id and p.user_id=:v)))
                """,java.util.Map.of("n",north,"w",west,"e",east,"v",applicantUser.getId()),String.class)
                .forEach(System.out::println);
        int bytes = 0;
        for (int i = -2; i < times.length; i++) {
            clearInvocations(maps,named);
            long start = System.nanoTime();
            var result = service.markers(applicantUser.getId(),request);
            if (i >= 0) times[i] = (System.nanoTime()-start)/1000;
            verify(maps,never()).points(any(),any(),any(),any());
            if (i == -2) {
                for (var inv : mockingDetails(named).getInvocations()) {
                    if (!inv.getMethod().getName().equals("query")) continue;
                    String sql = inv.getArgument(0);
                    SqlParameterSource args = inv.getArgument(1);
                    new NamedParameterJdbcTemplate(jdbc).queryForList(
                            "explain (analyze,buffers) " + sql,args,String.class).forEach(System.out::println);
                }
            }
            start = System.nanoTime();
            var baseline = grid.aggregate(maps.points(applicantUser.getId(),Instant.now(),criteria,box),
                    request.viewportBounds(),14,500,1000);
            if (i >= 0) base[i] = (System.nanoTime()-start)/1000;
            assertThat(result).usingRecursiveComparison().ignoringCollectionOrder().isEqualTo(baseline);
            assertThat(result.totalElements()).isEqualTo(count);
            assertThat(result.markers().size()+result.clusters().size()).isLessThanOrEqualTo(1000);
            bytes = objectMapper.writeValueAsBytes(result).length;
        }
        Arrays.sort(times);
        Arrays.sort(base);
        int p95 = (int)Math.ceil(times.length*0.95)-1;
        System.out.printf("map9 rows=%d old=%d p95us=%d bytes=%d%n",count,base[p95],times[p95],bytes);
    }
}
