package app.mockly.domain.meetup.service;

import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;

import java.util.regex.Pattern;

public record MapTile(int level, int x, int y) {

    public static final int MAX_LEVEL = 24;
    private static final Pattern ID = Pattern.compile("v1:(0|[1-9][0-9]?):(0|[1-9][0-9]{0,7}):(0|[1-9][0-9]{0,7})");

    public MapTile {
        if (level < 0 || level > MAX_LEVEL || x < 0 || y < 0 || x >= (1 << level) || y >= (1 << level)) {
            throw invalidTile();
        }
    }

    public static MapTile parse(String id) {
        if (id == null) {
            throw invalidTile();
        }
        var matcher = ID.matcher(id);
        if (!matcher.matches()) {
            throw invalidTile();
        }
        return new MapTile(Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
    }

    private static BusinessException invalidTile() {
        return new BusinessException(ApiStatusCode.VALIDATION_ERROR, "유효하지 않은 clusterId입니다.");
    }

    public String id() {
        return "v1:" + level + ":" + x + ":" + y;
    }

    public boolean contains(MapTile other) {
        int shift = other.level - level;
        return shift >= 0 && x == (other.x >> shift) && y == (other.y >> shift);
    }

    public static MapTile at(double latitude, double longitude, int level) {
        if (level < 0 || level > MAX_LEVEL || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw invalidTile();
        }
        int size = 1 << level;
        double radians = Math.toRadians(Math.clamp(latitude, -85.0511287798066, 85.0511287798066));
        double mercator = Math.log(Math.tan(Math.PI / 4 + radians / 2));
        int x = Math.min(size - 1, (int) ((longitude + 180) / 360 * size));
        int y = Math.clamp((int) ((1 - mercator / Math.PI) / 2 * size), 0, size - 1);

        // Resolve projection roundoff against the exact boundaries used by the repository.
        MapTile tile = new MapTile(level, x, y);
        if (longitude < tile.west()) {
            x--;
        } else if (longitude >= tile.east() && x < size - 1) {
            x++;
        }
        if (latitude > tile.north()) {
            y--;
        } else if (latitude <= tile.south() && y < size - 1) {
            y++;
        }
        return new MapTile(level, x, y);
    }

    public double west() {
        return x * 360.0 / (1 << level) - 180;
    }

    public double east() {
        return (x + 1) * 360.0 / (1 << level) - 180;
    }

    public double north() {
        return y == 0 ? 90 : latitudeAt(y);
    }

    public double south() {
        return y + 1 == (1 << level) ? -90 : latitudeAt(y + 1);
    }

    private double latitudeAt(int row) {
        // Use the same nanodegree boundary as PostgreSQL despite different libm rounding.
        return Math.rint(Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2.0 * row / (1 << level))))) * 1e9) / 1e9;
    }
}
