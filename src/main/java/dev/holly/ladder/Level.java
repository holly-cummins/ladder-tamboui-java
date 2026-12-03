package dev.holly.ladder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A level map, loaded from a plain-text file.
 * <p>
 * The file starts with {@code key: value} header lines, then a {@code ---} line, then the map.
 * Map characters (the editing alphabet, not what is drawn on screen):
 * <pre>
 *   #  rock floor / wall        H  ladder
 *   |  pipe wall (solid)
 *   &  treasure                 E  exit lift
 *   v  boulder dispenser         *  star that swallows boulders
 *          (boulders roll away from a | pipe beside a dispenser on the floor;
 *           a dispenser in mid-air has no pipe and just drops them)
 *   ^  spikes (deadly)          .  trampoline
 *   -  single-pass floor: solid until the lad steps off it, then gone until he dies
 *   @  player start             [  left end of the sign showing the level name
 *                                  (it hangs on chains from whatever is above)
 * </pre>
 * Header keys: {@code name}, {@code time} (seconds), {@code boulders} (most at once), {@code spawn} (average
 * ticks between boulders), {@code sign: vertical} (stack the name's letters down from the {@code [}) and
 * {@code map: 01.txt} (use that file's map instead of one of its own).
 * <p>
 * Ladders should run from the standing row of the lower floor, through the upper floor,
 * up to the standing row above it.
 */
public final class Level {

    public static final int WIDTH = 78;
    public static final int HEIGHT = 20;

    private static final String DIVIDER = "---";
    private static final int DEFAULT_TIME_LIMIT = 90;
    private static final int DEFAULT_MAX_BOULDERS = 4;
    private static final int DEFAULT_SPAWN_INTERVAL = 60;
    private static final Point DEFAULT_START = new Point(1, HEIGHT - 2);

    /** The clock and the boulders. */
    public record Rules(int timeLimit, int maxBoulders, int spawnInterval) {
        Rules withoutBoulders() {
            return new Rules(timeLimit, 0, spawnInterval);
        }
    }

    /**
     * The sign showing the level's name: its left end, or its top if the letters are stacked
     * {@code vertical}ly. It hangs on chains from whatever is above it.
     */
    public record Sign(int x, int y, boolean vertical) {
        static final Sign NONE = new Sign(-1, -1, false);

        public boolean exists() {
            return y >= 0;
        }
    }

    /** A level file split into its {@code key: value} header and its map rows. */
    private record Source(Map<String, String> header, List<String> map) {

        static Source split(List<String> lines) {
            Map<String, String> header = new HashMap<>();
            int i = 0;
            for (; i < lines.size() && !lines.get(i).strip().equals(DIVIDER); i++) {
                String line = lines.get(i);
                int colon = line.indexOf(':');
                if (colon > 0) {
                    header.put(line.substring(0, colon).strip(), line.substring(colon + 1).strip());
                }
            }
            return new Source(header, lines.subList(Math.min(i + 1, lines.size()), lines.size()));
        }

        int number(String key, int fallback) {
            return Integer.parseInt(header.getOrDefault(key, String.valueOf(fallback)));
        }
    }

    private final String name;
    private final Rules rules;
    private final Tile[][] tiles;
    private final Point start;
    private final Sign sign;
    private final List<Point> dispensers = new ArrayList<>();

    private Level(String name, Rules rules, Tile[][] tiles, Point start, Sign sign) {
        this.name = name;
        this.rules = rules;
        this.tiles = tiles;
        this.start = start;
        this.sign = sign;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                if (tiles[y][x] == Tile.DISPENSER) {
                    dispensers.add(new Point(x, y));
                }
            }
        }
    }

    /** The same level with no boulders, for planning a route around the rest of it. */
    Level withoutBoulders() {
        return new Level(name, rules.withoutBoulders(), tiles, start, sign);
    }

    /** Loads every level listed in {@code levels/index.txt} on the classpath. */
    public static List<Level> loadAll() {
        List<Level> levels = new ArrayList<>();
        for (String file : readLines("levels/index.txt")) {
            if (!file.isBlank()) {
                levels.add(parse(readLines("levels/" + file.strip())));
            }
        }
        if (levels.isEmpty()) {
            throw new IllegalStateException("No levels found in levels/index.txt");
        }
        return levels;
    }

    /**
     * Parses a level file. Its header may say {@code map: 01.txt} and leave out its own map, to replay
     * another level's layout under a different name, clock and boulder rate.
     */
    static Level parse(List<String> lines) {
        Source source = Source.split(lines);
        String borrowed = source.header().get("map");
        List<String> map = borrowed == null ? source.map() : Source.split(readLines("levels/" + borrowed)).map();

        Tile[][] tiles = new Tile[HEIGHT][WIDTH];
        Point start = DEFAULT_START;
        Point signAt = null;
        for (int y = 0; y < HEIGHT; y++) {
            String row = y < map.size() ? map.get(y) : "";
            for (int x = 0; x < WIDTH; x++) {
                char c = x < row.length() ? row.charAt(x) : ' ';
                if (c == '[') {
                    signAt = new Point(x, y);
                    c = ' ';
                }
                if (c == '@') {
                    start = new Point(x, y);
                    c = ' ';
                }
                tiles[y][x] = Tile.fromMapChar(c);
            }
        }
        Sign sign = signAt == null
                ? Sign.NONE
                : new Sign(signAt.x(), signAt.y(), "vertical".equals(source.header().get("sign")));
        Rules rules = new Rules(
                source.number("time", DEFAULT_TIME_LIMIT),
                source.number("boulders", DEFAULT_MAX_BOULDERS),
                source.number("spawn", DEFAULT_SPAWN_INTERVAL));
        return new Level(source.header().getOrDefault("name", "Unnamed"), rules, tiles, start, sign);
    }

    private static List<String> readLines(String resource) {
        InputStream in = Level.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException("Missing resource " + resource);
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A fresh, mutable copy of the tile grid, so treasure can be collected without changing the level. */
    public Tile[][] copyTiles() {
        Tile[][] copy = new Tile[HEIGHT][];
        for (int y = 0; y < HEIGHT; y++) {
            copy[y] = tiles[y].clone();
        }
        return copy;
    }

    public String name() { return name; }
    public Rules rules() { return rules; }
    public Sign sign() { return sign; }
    public List<Point> dispensers() { return dispensers; }
    public Point start() { return start; }
}
