package dev.holly.ladder;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The map as it is part-way through a game: the level's tiles, less the treasure picked up and the
 * single-pass floors walked over, and the rules for what blocks, supports and catches whatever moves on it.
 */
final class World {

    private static final Comparator<Point> ROW_THEN_COLUMN =
            Comparator.comparingInt(Point::y).thenComparingInt(Point::x);

    private final Tile[][] tiles;
    /** Single-pass floors that have gone, so a lost life can put them back. */
    private final Set<Point> crumbled = new LinkedHashSet<>();

    World(Level level) {
        this.tiles = level.copyTiles();
    }

    Tile tileAt(int x, int y) {
        if (x < 0 || x >= Level.WIDTH || y < 0 || y >= Level.HEIGHT) {
            return Tile.ROCK; // the edges of the map are solid
        }
        return tiles[y][x];
    }

    /** Empties the cell, as when treasure is picked up. */
    void clear(int x, int y) {
        tiles[y][x] = Tile.EMPTY;
    }

    /** Removes the single-pass floor at (x, y), remembering it for {@link #restoreCrumbled()}. */
    void crumble(int x, int y) {
        clear(x, y);
        crumbled.add(new Point(x, y));
    }

    void restoreCrumbled() {
        for (Point p : crumbled) {
            tiles[p.y()][p.x()] = Tile.CRUMBLE;
        }
        crumbled.clear();
    }

    /**
     * Which single-pass floors have gone near (x, y), for telling one state of the level from another.
     * Floors far away are left out: counting every combination of cells walked and cells jumped over
     * would make a level's states multiply out of control.
     */
    String crumbleKeyNear(int x, int y, int reachX, int reachY) {
        return crumbled.stream()
                .filter(p -> Math.abs(p.x() - x) <= reachX && Math.abs(p.y() - y) <= reachY)
                .sorted(ROW_THEN_COLUMN)
                .toList()
                .toString();
    }

    boolean isLadder(int x, int y) {
        return tileAt(x, y) == Tile.LADDER;
    }

    /** Rock, pipe walls and single-pass floors block movement. */
    boolean isSolid(int x, int y) {
        return switch (tileAt(x, y)) {
            case ROCK, WALL, CRUMBLE -> true;
            default -> false;
        };
    }

    boolean canEnter(int x, int y) {
        return !isSolid(x, y);
    }

    /** True if something at (x, y) would stand rather than fall. */
    boolean isSupported(int x, int y) {
        if (y + 1 >= Level.HEIGHT) {
            return false;
        }
        return isSolid(x, y + 1) || isLadder(x, y + 1);
    }
}
