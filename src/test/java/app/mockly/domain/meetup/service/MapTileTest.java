package app.mockly.domain.meetup.service;

import app.mockly.global.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

class MapTileTest {

    @Test
    void canonicalIdAndHierarchy() {
        MapTile tile = MapTile.at(37.55, 126.92, 24);
        assertThat(MapTile.parse(tile.id())).isEqualTo(tile);
        assertThat(MapTile.parse("v1:1:1:0").contains(tile)).isTrue();
        assertThat(tile.contains(tile)).isTrue();
        assertThat(tile.contains(new MapTile(0, 0, 0))).isFalse();
        assertThat(new MapTile(1, 0, 0).contains(tile)).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "v2:1:0:0", "v1:1:0", "v1:1:0:0:", "v1:1:-1:0",
            "v1:1:2:0", "v1:0:0:1", "v1:25:0:0", "v1:24:999999999999:0", "v1:2:01:1"})
    void rejectsInvalidIds(String id) {
        assertThatThrownBy(() -> MapTile.parse(id)).isInstanceOf(BusinessException.class);
    }

    @Test
    void edgesBelongToEastAndSouthTilesIncludingAtProjectionLimits() {
        assertThat(MapTile.at(0, 0, 1).id()).isEqualTo("v1:1:1:1");
        MapTile nw = MapTile.at(90, -180, 1);
        MapTile se = MapTile.at(-90, 180, 1);
        assertThat(nw).isEqualTo(new MapTile(1, 0, 0));
        assertThat(se).isEqualTo(new MapTile(1, 1, 1));
        assertThat(nw.north()).isEqualTo(90);
        assertThat(nw.west()).isEqualTo(-180);
        assertThat(se.south()).isEqualTo(-90);
        assertThat(se.east()).isEqualTo(180);

        for (int level = 2; level <= 24; level++) {
            MapTile tile = MapTile.at(37.55, 126.92, level);
            assertThat(MapTile.at(tile.north(), tile.west(), level)).isEqualTo(tile);
            assertThat(MapTile.at(Math.nextUp(tile.south()), Math.nextDown(tile.east()), level))
                    .isEqualTo(tile);
            assertThat(MapTile.at(tile.south(), tile.east(), level))
                    .isEqualTo(new MapTile(level, tile.east() == 180 ? tile.x() : tile.x() + 1, tile.y() + 1));
        }
    }
}
