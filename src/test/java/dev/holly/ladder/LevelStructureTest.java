package dev.holly.ladder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Checks that hold for every shipped level, so a new one can't quietly break the rules the others keep. */
class LevelStructureTest {

    /** Of the {@link Autopilot#SEEDS_TO_TRY} ways the boulders can fall, at least this many leave the route alive. */
    private static final int MIN_SURVIVING_SEEDS = 3;

    private static Level byName(List<Level> levels, String name) {
        return levels.stream().filter(l -> l.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void everyLevelStartsOnSolidGround() {
        for (Level level : Level.loadAll()) {
            Tile[][] tiles = level.copyTiles();
            Point start = level.start();
            assertEquals(Tile.EMPTY, tiles[start.y()][start.x()], level.name() + ": the start is in open air");
            Tile below = tiles[start.y() + 1][start.x()];
            assertTrue(below == Tile.ROCK || below == Tile.CRUMBLE, level.name() + ": the lad starts with nothing under him");
        }
    }

    @Test
    void everyLevelHasAnExitAndAStarToSwallowBoulders() {
        for (Level level : Level.loadAll()) {
            List<Tile> all = Arrays.stream(level.copyTiles()).flatMap(Arrays::stream).toList();
            assertTrue(all.contains(Tile.EXIT), level.name() + " has no exit");
            assertTrue(all.contains(Tile.PIT), level.name() + " has no star, so boulders would pile up");
        }
    }

    /**
     * A single-pass floor that has gone must lead somewhere on purpose: down onto spikes, or into the box
     * the exit sits in. Anything else leaves the lad stranded on a floor he can't get back from.
     */
    @Test
    void whatLiesBelowASinglePassFloorIsSpikesOrTheExit() {
        for (Level level : Level.loadAll()) {
            Tile[][] tiles = level.copyTiles();
            for (int y = 0; y < Level.HEIGHT; y++) {
                for (int x = 0; x < Level.WIDTH; x++) {
                    if (tiles[y][x] != Tile.CRUMBLE) {
                        continue;
                    }
                    assertTrue(fallsOntoSpikesOrExit(tiles, x, y + 1), level.name() + ": the floor at " + x + "," + y
                            + " drops the lad somewhere he can stand");
                }
            }
        }
    }

    /** Drops from (x, y) as the lad would: through anything he can walk through, until he lands or is killed. */
    private static boolean fallsOntoSpikesOrExit(Tile[][] tiles, int x, int y) {
        for (int row = y; row < Level.HEIGHT; row++) {
            switch (tiles[row][x]) {
                case SPIKES, EXIT -> {
                    return true;
                }
                case ROCK, WALL, LADDER -> {
                    return false;
                }
                default -> { }
            }
        }
        return false;
    }

    @Test
    void laterLevelsRepeatEarlierMapsMoreHarshly() {
        List<Level> levels = Level.loadAll();
        String[][] repeats = {{"Morning Cup", "Afternoon Cup"}, {"Double Shot", "Triple Shot"},
                {"Espresso Express", "Ristretto Rush"}};
        for (String[] pair : repeats) {
            Level first = byName(levels, pair[0]);
            Level again = byName(levels, pair[1]);
            Level.Rules was = first.rules();
            Level.Rules now = again.rules();
            assertTrue(now.timeLimit() < was.timeLimit(), pair[1] + ": less time");
            assertTrue(now.spawnInterval() < was.spawnInterval(), pair[1] + ": boulders more often");
            assertTrue(now.maxBoulders() > was.maxBoulders(), pair[1] + ": and more of them at once");
            Tile[][] a = first.copyTiles();
            Tile[][] b = again.copyTiles();
            for (int y = 0; y < Level.HEIGHT; y++) {
                assertTrue(Arrays.equals(a[y], b[y]), pair[1] + ": same map as " + pair[0] + ", row " + y);
            }
        }
    }

    /** The solver ignores boulders, so check the route it finds isn't hopeless once they are on. */
    @Test
    void everyLevelCanBeSurvivedWithBouldersOn() {
        List<Level> levels = Level.loadAll();
        for (int n = 1; n <= levels.size(); n++) {
            List<Autopilot.Input> route = Autopilot.solve(levels.get(n - 1));
            int surviving = 0;
            for (long seed = 1; seed <= Autopilot.SEEDS_TO_TRY; seed++) {
                if (Autopilot.survives(levels, n, seed, route)) {
                    surviving++;
                }
            }
            System.out.printf("level %d %s: route survives %d of %d seeds%n", n, levels.get(n - 1).name(), surviving,
                    Autopilot.SEEDS_TO_TRY);
            assertTrue(surviving >= MIN_SURVIVING_SEEDS,
                    levels.get(n - 1).name() + ": the planned route survives only " + surviving + " seeds");
        }
    }
}
