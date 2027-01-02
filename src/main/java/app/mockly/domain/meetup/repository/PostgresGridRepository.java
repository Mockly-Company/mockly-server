package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.request.MapBounds;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Cluster;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import app.mockly.domain.meetup.service.MapTile;
import app.mockly.domain.meetup.service.MeetupGridPolicy;
import app.mockly.domain.meetup.service.SpatialDistancePolicy.BoundingBox;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
@RequiredArgsConstructor
public class PostgresGridRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final MeetupGridPolicy grid;

    // Keep visibility identical to LocalInterviewMeetupRepository.BASE_BOUNDING_BOX_WHERE.
    private static final String SEARCH = """
            with eligible as (
              select m.id, m.current_participants, m.max_participants,
                     m.approximate_latitude lat, m.approximate_longitude lng
              from local_interview_meetup m
              where m.starts_at > :now and m.cancelled_at is null and m.hidden_at is null
                and m.approximate_latitude between :south and :north
                and m.approximate_longitude between :west and :east
                and m.host_user_id not in (select blocked_id from user_block where blocker_id=:viewer)
                and (m.host_user_id not in (select blocker_id from user_block where blocked_id=:viewer)
                     or m.id in (select meetup_id from local_interview_meetup_participant where user_id=:viewer))
            """;

    private static final String RADIUS = """
              and sin((m.approximate_latitude-:lat)*0.008726646259971648)
                * sin((m.approximate_latitude-:lat)*0.008726646259971648)
                + :cosLat * cos(m.approximate_latitude*0.017453292519943295)
                * sin((m.approximate_longitude-:lng)*0.008726646259971648)
                * sin((m.approximate_longitude-:lng)*0.008726646259971648) < :h
            """;

    // libm rounding can differ from Java at a nanodegree boundary. Use one expression for both paths.
    private static final String LATITUDE = "round(degrees(atan(sinh(pi()*(1-2.0::float8*%s/n))))*1e9)/1e9";

    public List<MeetupMapRepository.TileBounds> bounds(List<MapTile> tiles) {
        if (tiles.isEmpty()) return List.of();
        var params = new MapSqlParameterSource()
                .addValue("rows", tiles.stream().map(MapTile::y).toArray(Integer[]::new))
                .addValue("sizes", tiles.stream().map(t -> 1 << t.level()).toArray(Integer[]::new));
        return jdbc.query("""
                select case when y=0 then 90 else %s end north,
                       case when y=n-1 then -90 else %s end south, ord
                from unnest(:rows::int[], :sizes::int[]) with ordinality as t(y,n,ord)
                """.formatted(LATITUDE.formatted("y"), LATITUDE.formatted("(y+1)")), params,
                (rs, i) -> {
                    var tile = tiles.get(rs.getInt("ord") - 1);
                    return new MeetupMapRepository.TileBounds(tile.west(), tile.east(),
                            rs.getDouble("north"), rs.getDouble("south"));
                });
    }

    // Match MapTile.at: east and south own internal boundaries; clamp world edges.
    private static final String PROJECT = """
            ), locations as (
              select lat,lng,count(*) weight,min(id::text)::uuid id,
                     min(current_participants) current_participants,min(max_participants) max_participants
              from eligible group by lat,lng
            ), projected as materialized (
              select *, :n n, least(:n-1, floor((lng+180)/360*:n)::int) col,
                 greatest(0,least(:n-1,floor((1-ln(tan(pi()/4+radians(
                     greatest(-85.0511287798066,least(85.0511287798066,lat)))/2))/pi())/2*:n)::int)) rownum,
                 lat between :vs and :vn and lng between :vw and :ve visible
              from locations
            ), points as (
              select *, col - case when lng < col*360.0::float8/:n-180 then 1 else 0 end x,
                 rownum + case
                   when rownum>0 and lat>%s then -1
                   when rownum<:n-1 and lat<=%s then 1
                   else 0 end y
              from projected
            )
            """.formatted(LATITUDE.formatted("rownum"), LATITUDE.formatted("(rownum+1)"));

    private static final String REPRESENTATIVES = """
            , means as (
              select *,sum(weight) over cell cnt,
                     (sum(lat::numeric*weight) over cell / sum(weight) over cell)::float8 cy,
                     (sum(lng::numeric*weight) over cell / sum(weight) over cell)::float8 cx,
                     bool_or(visible) over cell and :adaptive prefer_visible
              from members window cell as (partition by z,tx,ty)
            ), distances as (
              select *, sqrt((lat-cy)*(lat-cy)+(lng-cx)*(lng-cx)) d
              from means
              where not prefer_visible or visible
            ), ranked as (
              select *,min(d) over(partition by z,tx,ty) nearest from distances
            )
            select distinct on(z,tx,ty) z,tx,ty,cnt,id,lat,lng,current_participants,max_participants
            from ranked where d<=nearest+4*power(2.0::float8,
                floor(ln(greatest(abs(cx),abs(cy),1e-200::float8))/ln(2.0::float8))-52)
            order by z,tx,ty,id
            """;

    public GetMeetupMarkersResponse aggregate(UUID viewer, Instant now, MeetupSearchCriteria c,
            BoundingBox box, MapBounds viewport, int level, int budget) {
        var p = new MapSqlParameterSource()
                .addValue("now", Timestamp.from(now)).addValue("viewer", viewer)
                .addValue("south", box.minLat()).addValue("north", box.maxLat())
                .addValue("west", box.minLng()).addValue("east", box.maxLng())
                .addValue("vs", viewport.swLat()).addValue("vn", viewport.neLat())
                .addValue("vw", viewport.swLng()).addValue("ve", viewport.neLng())
                .addValue("n", 1 << level).addValue("level", level);
        String sql = SEARCH + filter(p,"job_category",c.jobCategory()) + filter(p,"job_role",c.jobRole())
                + filter(p,"interview_type",c.interviewType()) + filter(p,"experience_level",c.experienceLevel());
        if (box.radiusMode()) {
            sql += RADIUS;
            p.addValue("lat",box.originLat()).addValue("lng",box.originLng())
                    .addValue("cosLat",box.cosOriginLat()).addValue("h",box.maxHaversineH());
        }
        sql += PROJECT;
        var cells = jdbc.query(sql + "select x,y,sum(weight),bool_or(visible) from points group by x,y", p,
                (r,i) -> new MeetupGridPolicy.Summary(new MapTile(level,r.getInt(1),r.getInt(2)),
                        r.getInt(3),r.getBoolean(4)));
        boolean adaptive = cells.size() > budget;
        if (cells.size() == 1) {
            var only = cells.getFirst();
            var cluster = jdbc.queryForObject(sql + """
                    , centre as (
                      select (sum(lat::numeric*weight)/sum(weight))::float8 cy,
                             (sum(lng::numeric*weight)/sum(weight))::float8 cx from locations
                    ), distances as (
                      select lat,lng,id,sqrt((lat-cy)*(lat-cy)+(lng-cx)*(lng-cx)) d,
                             4*power(2.0::float8,floor(ln(greatest(abs(cx),abs(cy),1e-200::float8))
                             /ln(2.0::float8))-52) tolerance from locations cross join centre
                    )
                    select lat,lng from distances where d<=(select min(d) from distances)+tolerance
                    order by id limit 1
                    """,p,(r,i) -> new Cluster(only.tile().id(),r.getDouble(1),r.getDouble(2),only.count()));
            return new GetMeetupMarkersResponse(only.count(),false,List.of(),List.of(cluster));
        }
        p.addValue("adaptive", adaptive);
        String members = ", members as materialized (select *, :level z,x tx,y ty from points)";
        if (adaptive) {
            var tiles = grid.allocate(cells, level, budget);
            // Non-overlapping leaves allow the last occupied level to be the default.
            var byLevel = new TreeMap<Integer,List<Long>>();
            for (var tile : tiles) {
                byLevel.computeIfAbsent(tile.level(), k -> new ArrayList<>())
                        .add(((long) tile.x() << 24) + tile.y());
            }
            String depth = Integer.toString(byLevel.lastKey());
            if (byLevel.size() > 1) {
                var expression = new StringBuilder("case ");
                for (int z : byLevel.headMap(byLevel.lastKey()).keySet()) {
                    int shift = level-z;
                    expression.append("when (((x >> ").append(shift).append(")::bigint << 24) + (y >> ")
                            .append(shift).append(")) in (select unnest(:keys").append(z)
                            .append("::bigint[])) then ").append(z).append(" ");
                    p.addValue("keys"+z, byLevel.get(z).toArray(Long[]::new));
                }
                depth = expression + "else " + depth + " end";
            }
            members = ", assigned as materialized (select *, " + depth + " z from points), "
                    + "members as materialized (select *, x >> (:level-z) tx, y >> (:level-z) ty from assigned)";
        }
        List<Marker> markers = new ArrayList<>();
        List<Cluster> clusters = new ArrayList<>();
        jdbc.query(sql + members + REPRESENTATIVES, p, r -> {
            int count = r.getInt("cnt");
            if (count == 1) {
                markers.add(new Marker(r.getObject("id",UUID.class),r.getDouble("lat"),r.getDouble("lng"),
                        r.getInt("current_participants"),r.getInt("max_participants")));
            } else {
                var tile = new MapTile(r.getInt("z"),r.getInt("tx"),r.getInt("ty"));
                clusters.add(new Cluster(tile.id(),r.getDouble("lat"),r.getDouble("lng"),count));
            }
        });
        long total = markers.size() + clusters.stream().mapToLong(Cluster::meetupCount).sum();
        return new GetMeetupMarkersResponse(total, adaptive, markers, clusters);
    }

    private static String filter(MapSqlParameterSource params, String column, Enum<?> value) {
        if (value == null) return "";
        params.addValue(column, value.name());
        return " and m." + column + " = :" + column + " ";
    }
}
