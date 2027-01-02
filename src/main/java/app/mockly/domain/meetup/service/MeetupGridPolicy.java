package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.dto.request.MapBounds;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Cluster;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;

@Component
public class MeetupGridPolicy {

    private static final Comparator<Cell> TILE_ORDER = Comparator
            .comparingInt((Cell cell) -> cell.tile.level())
            .thenComparingInt(cell -> cell.tile.x())
            .thenComparingInt(cell -> cell.tile.y());

    public GetMeetupMarkersResponse aggregate(List<Marker> points, MapBounds viewport,
                                              int level, int threshold, int budget) {
        if (points.size() <= threshold) {
            return new GetMeetupMarkersResponse(points.size(), false, points, List.of());
        }

        Cell root = new Cell(new MapTile(0, 0, 0));
        for (Marker marker : points) {
            boolean visible = marker.latitude() >= viewport.swLat() && marker.latitude() <= viewport.neLat()
                    && marker.longitude() >= viewport.swLng() && marker.longitude() <= viewport.neLng();
            root.add(new Point(marker, MapTile.at(marker.latitude(), marker.longitude(), level), visible, 1));
        }

        List<Cell> leaves = partition(root, level, budget);
        boolean viewportDependent = leaves.stream().anyMatch(c -> c.count > 1 && c.tile.level() < level);
        List<Marker> markers = new ArrayList<>();
        List<Cluster> clusters = new ArrayList<>();
        for (Cell leaf : leaves) {
            if (leaf.count == 1) {
                markers.add(leaf.points.getFirst().marker);
            } else {
                Marker representative = leaf.representative(viewportDependent);
                clusters.add(new Cluster(leaf.tile.id(), representative.latitude(),
                        representative.longitude(), leaf.count));
            }
        }
        return new GetMeetupMarkersResponse(points.size(), viewportDependent, markers, clusters);
    }

    public record Summary(MapTile tile, int count, boolean visible) {}

    public List<MapTile> allocate(List<Summary> summaries, int level, int budget) {
        Cell root = new Cell(new MapTile(0, 0, 0));
        for (var summary : summaries) {
            root.add(new Point(null, summary.tile(), summary.visible(), summary.count()));
        }
        return partition(root, level, budget).stream().map(c -> c.tile).toList();
    }

    private List<Cell> partition(Cell root, int level, int budget) {
        var pending = new PriorityQueue<>(Comparator.comparing((Cell cell) -> !cell.visible)
                .thenComparing(TILE_ORDER));
        pending.add(root);
        List<Cell> leaves = new ArrayList<>();
        while (!pending.isEmpty()) {
            Cell cell = pending.remove();
            if (cell.count == 1 || cell.tile.level() == level) {
                leaves.add(cell);
                continue;
            }
            var children = cell.split();
            // A one-child split costs no extra slots, even when the budget is full.
            if (leaves.size() + pending.size() + children.size() <= budget) {
                pending.addAll(children);
            } else {
                leaves.add(cell);
            }
        }

        leaves.sort(TILE_ORDER);
        return leaves;
    }

    private record Point(Marker marker, MapTile target, boolean visible, int count) {
    }

    private static final class Cell {
        private final MapTile tile;
        private final List<Point> points = new ArrayList<>();
        private boolean visible;
        private int count;

        private Cell(MapTile tile) {
            this.tile = tile;
        }

        private void add(Point point) {
            points.add(point);
            count += point.count;
            visible |= point.visible;
        }

        private List<Cell> split() {
            int next = tile.level() + 1;
            var children = new HashMap<MapTile, Cell>(4);
            for (Point point : points) {
                int shift = point.target.level() - next;
                MapTile child = new MapTile(next, point.target.x() >> shift, point.target.y() >> shift);
                children.computeIfAbsent(child, Cell::new).add(point);
            }
            return List.copyOf(children.values());
        }

        private Marker representative(boolean viewportDependent) {
            double latitude = points.stream().mapToDouble(p -> p.marker.latitude()).average().orElseThrow();
            double longitude = points.stream().mapToDouble(p -> p.marker.longitude()).average().orElseThrow();
            // A rounded decimal midpoint can move two equal distances a few ulps apart.
            double tolerance = 4 * Math.ulp(Math.max(Math.abs(latitude), Math.abs(longitude)));
            var candidates = points.stream()
                    .filter(p -> !viewportDependent || !visible || p.visible)
                    .map(Point::marker)
                    .toList();
            java.util.function.ToDoubleFunction<Marker> distance =
                    m -> Math.hypot(m.latitude() - latitude, m.longitude() - longitude);
            double nearest = candidates.stream().mapToDouble(distance).min().orElseThrow();
            return candidates.stream()
                    .filter(m -> distance.applyAsDouble(m) <= nearest + tolerance)
                    .min(Comparator.comparing(m -> m.meetupId().toString()))
                    .orElseThrow();
        }
    }
}
