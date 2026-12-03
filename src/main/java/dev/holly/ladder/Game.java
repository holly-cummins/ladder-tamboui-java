package dev.holly.ladder;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * All game state and rules. Advanced one fixed tick at a time by {@link #tick()}; knows nothing
 * about the terminal.
 */
public final class Game {

    public enum State { TITLE, HOW_TO_PLAY, PLAYING, PAUSED, DYING, LEVEL_DONE, GAME_OVER, THE_END }

    /** Ticks per second of the game clock; {@link Main} drives {@link #tick()} at this rate. */
    public static final int TICKS_PER_SECOND = 16;

    static final int PLAYER_PERIOD = 2;          // player moves every N ticks
    static final int STARTING_LIVES = 4;
    static final int[] JUMP_ARC = {-1, -1, 0, 1, 1};
    static final int TREASURE_POINTS = 100;
    static final int EFFECT_TICKS = 10;   // how long a burst or sparkle lasts
    static final int WIPE_TICKS = 12;     // how long a new level takes to appear

    /** Things worth a flourish on screen. */
    public enum EffectKind { SWALLOW, SPARKLE }

    /** A star swallowing a boulder, or treasure being picked up, at (x, y) on game tick {@code start}. */
    public record Effect(EffectKind kind, int x, int y, long start) {}

    private final List<Effect> effects = new ArrayList<>();
    /** Single-pass floor cells that have gone, as {x, y}; they come back when the lad does. */
    private final List<int[]> crumbled = new ArrayList<>();
    private long levelStartTick;
    static final int TIME_BONUS_PER_SECOND = 10;

    private static final int DYING_TICKS = 30;
    private static final int LEVEL_DONE_TICKS = 40;

    private final List<Level> levels;
    private final Random random;

    private State state = State.TITLE;
    private int levelIndex;
    private int loop;                // how many times every level has been completed
    private Level level;
    private Tile[][] tiles;
    private final Player player = new Player();
    private final List<Boulder> boulders = new ArrayList<>();

    private long ticks;
    private int stateTicks;
    private int timeLeftTicks;
    private int nextSpawnTick;
    private boolean howToPlayShown; // the how-to-play screen is shown before the first game only
    private boolean finite;         // the game ends at the top of the first ladder
    private int score;
    private int lives;
    private int highScore;

    public Game(List<Level> levels, Random random) {
        this.levels = levels;
        this.random = random;
    }

    // ---------------------------------------------------------------- input

    /**
     * Starts running left. In mid-air this steers the jump too: the arc keeps going but the lad can stop
     * or turn round.
     */
    public void left() { steer(-1); }

    public void right() { steer(1); }

    private void steer(int dir) {
        if (state == State.PLAYING) {
            player.dir = dir;
            if (player.jumpStep >= 0) {
                player.jumpDir = dir;
            }
        }
    }

    /**
     * Asks to climb up. The request waits, while you run, jump or fall, until the lad reaches a ladder
     * it can climb, so one press is enough and you can press it early.
     */
    public void up() {
        if (state == State.PLAYING) {
            player.wantVert = -1;
        }
    }

    /** Asks to climb down: like {@link #up()}, it waits for a ladder going down. */
    public void down() {
        if (state == State.PLAYING) {
            player.wantVert = 1;
        }
    }

    /**
     * Stops running, or stops on the spot partway up or down a ladder, and forgets any climb request.
     * In mid-air the jump's arc carries on but stops moving sideways.
     */
    public void stop() {
        if (state == State.PLAYING) {
            player.dir = 0;
            player.climbing = 0;
            player.wantVert = 0;
            player.wantJump = false;
            if (player.jumpStep >= 0) {
                player.jumpDir = 0;
            }
        }
    }

    public void jump() {
        if (state == State.PLAYING) {
            player.wantJump = true;
        }
    }

    /** Space/Enter on non-playing screens. */
    public void confirm() {
        switch (state) {
            case TITLE -> {
                if (howToPlayShown) {
                    newGame();
                } else {
                    howToPlayShown = true;
                    state = State.HOW_TO_PLAY;
                }
            }
            case HOW_TO_PLAY, GAME_OVER -> newGame();
            case PAUSED -> state = State.PLAYING;
            case PLAYING -> jump();
            default -> { }
        }
    }

    public void togglePause() {
        if (state == State.PLAYING) {
            state = State.PAUSED;
        } else if (state == State.PAUSED) {
            state = State.PLAYING;
        }
    }

    // ---------------------------------------------------------------- lifecycle

    void newGame() {
        newGameAt(0);
    }

    /**
     * A finite game: no title, no instructions, straight into the first level, and it's all over the moment
     * the lad reaches the top of a ladder. Finite games are frustrating; that's the point.
     */
    public void startFinite() {
        finite = true;
        howToPlayShown = true;
        newGame();
    }

    /**
     * Cheat: from the title screen, starts a new game on level {@code number} (1 is the first) instead.
     * Ignored anywhere else, or if there's no such level.
     */
    public void cheatToLevel(int number) {
        if ((state == State.TITLE || state == State.HOW_TO_PLAY) && number >= 1 && number <= levels.size()) {
            howToPlayShown = true;
            newGameAt(number - 1);
        }
    }

    private void newGameAt(int index) {
        score = 0;
        lives = STARTING_LIVES;
        loop = 0;
        startLevel(index);
    }

    void startLevel(int index) {
        levelIndex = index;
        level = levels.get(index);
        tiles = level.copyTiles();
        crumbled.clear();
        effects.clear();
        levelStartTick = ticks;
        respawn();
    }

    private void respawn() {
        for (int[] c : crumbled) {
            tiles[c[1]][c[0]] = Tile.CRUMBLE;
        }
        crumbled.clear();
        player.reset(level.startX(), level.startY());
        boulders.clear();
        timeLeftTicks = level.timeLimit() * TICKS_PER_SECOND;
        nextSpawnTick = 0;
        stateTicks = 0;
        state = State.PLAYING;
    }

    // ---------------------------------------------------------------- simulation

    public void tick() {
        ticks++;
        stateTicks++;
        effects.removeIf(e -> ticks - e.start() > EFFECT_TICKS);
        switch (state) {
            case PLAYING -> playTick();
            case DYING -> {
                if (stateTicks >= DYING_TICKS) {
                    lives--;
                    if (lives <= 0) {
                        highScore = Math.max(highScore, score);
                        state = State.GAME_OVER;
                        stateTicks = 0;
                    } else {
                        respawn();
                    }
                }
            }
            case LEVEL_DONE -> {
                if (stateTicks >= LEVEL_DONE_TICKS) {
                    int next = levelIndex + 1;
                    if (next >= levels.size()) {
                        next = 0;
                        loop++;
                    }
                    startLevel(next);
                }
            }
            default -> { }
        }
    }

    private void playTick() {
        if (--timeLeftTicks <= 0) {
            die();
            return;
        }
        spawnBoulders();
        if (stateTicks % PLAYER_PERIOD == 0) {
            int yBefore = player.y;
            int xBefore = player.x;
            stepPlayer();
            crumbleBehind(xBefore, yBefore);
            if (state != State.PLAYING) {
                return; // the end
            }
            if (player.y > yBefore) {
                bounceOffTrampoline();
            }
            if (checkPlayerCell() || hitByBoulder()) {
                return;
            }
        }
        if (stateTicks % boulderPeriod() == 0) {
            stepBoulders();
            hitByBoulder();
        }
    }

    int boulderPeriod() {
        return Math.max(1, 3 - loop);
    }

    private void spawnBoulders() {
        if (stateTicks < nextSpawnTick || boulders.size() >= level.maxBoulders() || level.dispensers().isEmpty()) {
            return;
        }
        int[] dispenser = level.dispensers().get(random.nextInt(level.dispensers().size()));
        boulders.add(new Boulder(dispenser[0], dispenser[1], launchDirection(dispenser[0], dispenser[1])));
        int interval = level.spawnInterval();
        nextSpawnTick = stateTicks + interval / 2 + random.nextInt(Math.max(1, interval));
    }

    /** A single-pass floor goes the moment the lad is no longer standing where he stood on it. */
    private void crumbleBehind(int x, int y) {
        if ((player.x != x || player.y != y) && tileAt(x, y + 1) == Tile.CRUMBLE) {
            tiles[y + 1][x] = Tile.EMPTY;
            crumbled.add(new int[] {x, y + 1});
        }
    }

    private void stepPlayer() {
        Player p = player;
        if (p.jumpStep >= 0) {
            if (!grabLadderInMidAir()) {
                stepJump();
            }
            return;
        }

        boolean supported = isSupported(p.x, p.y);
        if (!supported && p.climbing == 0) {
            if (!grabLadderInMidAir()) {
                p.y++; // fall
            }
            return;
        }

        if (p.wantJump && p.climbing != 0) {
            p.wantJump = false; // no jumping off the middle of a ladder
        }
        if (p.wantJump) {
            p.wantJump = false;
            p.climbing = 0; // keep any up/down request: it grabs a ladder met in mid-air
            p.jumpDir = p.dir;
            p.jumpStep = 0;
            stepJump();
            return;
        }

        // Grab a ladder if one was requested and is here.
        if (p.wantVert == -1 && isLadder(p.x, p.y) && isLadder(p.x, p.y - 1)) {
            p.climbing = -1;
            p.wantVert = 0;
            p.dir = 0;
        } else if (p.wantVert == 1 && isLadder(p.x, p.y + 1)) {
            p.climbing = 1;
            p.wantVert = 0;
            p.dir = 0;
        }

        if (p.climbing != 0) {
            // Step off sideways once there is floor to step onto.
            if (p.dir != 0 && canEnter(p.x + p.dir, p.y) && isSupported(p.x + p.dir, p.y)) {
                p.climbing = 0;
                p.x += p.dir;
                return;
            }
            int ny = p.y + p.climbing;
            boolean canClimb = p.climbing < 0 ? isLadder(p.x, ny) : isLadder(p.x, p.y + 1);
            if (canClimb) {
                p.y = ny;
            }
            boolean more = p.climbing < 0 ? isLadder(p.x, p.y - 1) : isLadder(p.x, p.y + 1);
            if (!more) {
                if (finite && p.climbing < 0) {
                    highScore = Math.max(highScore, score);
                    state = State.THE_END;
                    stateTicks = 0;
                }
                p.climbing = 0; // any direction pressed during the climb carries on from here
            }
            return;
        }

        if (p.dir != 0) {
            if (canEnter(p.x + p.dir, p.y)) {
                p.x += p.dir;
            } else {
                p.dir = 0;
            }
        }
    }

    /**
     * Jumping or falling onto a ladder grabs it if up or down has been asked for, so jumping onto a ladder
     * is a way to reach ones that don't come down to the floor. There's no climbing in mid-air: the lad only
     * catches a ladder when lined up with it.
     */
    private boolean grabLadderInMidAir() {
        Player p = player;
        if (p.wantVert == 0 || !isLadder(p.x, p.y)) {
            return false;
        }
        p.jumpStep = -1;
        p.jumpDir = 0;
        p.dir = 0;
        p.climbing = p.wantVert;
        p.wantVert = 0;
        return true;
    }

    private void stepJump() {
        Player p = player;
        int dy = JUMP_ARC[p.jumpStep];
        if (p.jumpDir != 0) {
            if (canEnter(p.x + p.jumpDir, p.y)) {
                p.x += p.jumpDir;
            } else {
                p.jumpDir = 0;
            }
        }
        if (dy < 0) {
            if (canEnter(p.x, p.y - 1)) {
                p.y--;
            } else {
                p.jumpStep = 2; // bumped head: start coming down
            }
        } else if (dy > 0) {
            if (isSupported(p.x, p.y)) {
                p.jumpStep = -1; // landed early
                return;
            }
            p.y++;
        }
        p.jumpStep++;
        if (p.jumpStep >= JUMP_ARC.length) {
            p.jumpStep = -1;
        }
    }

    /** Landing on a trampoline launches the player into a jump in a random direction. */
    private void bounceOffTrampoline() {
        Player p = player;
        if (tileAt(p.x, p.y) != Tile.TRAMPOLINE || !isSupported(p.x, p.y)) {
            return;
        }
        p.climbing = 0;
        p.wantVert = 0;
        p.wantJump = false;
        p.jumpDir = random.nextInt(3) - 1;
        p.dir = p.jumpDir;
        p.jumpStep = 0;
    }

    /** Boulders leave a dispenser away from the pipe beside it; with no pipe, either way. */
    int launchDirection(int x, int y) {
        boolean pipeLeft = tileAt(x - 1, y) == Tile.WALL;
        boolean pipeRight = tileAt(x + 1, y) == Tile.WALL;
        if (pipeLeft != pipeRight) {
            return pipeLeft ? 1 : -1;
        }
        return random.nextBoolean() ? 1 : -1;
    }

    /** Boulders only obey gravity and momentum: they fall, keep rolling the same way, and bounce off walls. */
    private void stepBoulders() {
        for (Iterator<Boulder> it = boulders.iterator(); it.hasNext(); ) {
            Boulder c = it.next();
            if (!isSupported(c.x, c.y)) {
                c.y++;
            } else if (canEnter(c.x + c.dir, c.y)) {
                c.x += c.dir;
            } else {
                c.dir = -c.dir;
            }
            if (c.y >= Level.HEIGHT || tileAt(c.x, c.y) == Tile.PIT) {
                if (c.y < Level.HEIGHT) {
                    effects.add(new Effect(EffectKind.SWALLOW, c.x, c.y, ticks));
                }
                it.remove();
            }
        }
    }

    /** Handles whatever the player is standing in. Returns true if the state changed. */
    private boolean checkPlayerCell() {
        Tile t = tileAt(player.x, player.y);
        switch (t) {
            case TREASURE -> {
                tiles[player.y][player.x] = Tile.EMPTY;
                score += TREASURE_POINTS;
                effects.add(new Effect(EffectKind.SPARKLE, player.x, player.y, ticks));
            }
            case SPIKES -> {
                die();
                return true;
            }
            case EXIT -> {
                score += (timeLeftTicks / TICKS_PER_SECOND) * TIME_BONUS_PER_SECOND;
                highScore = Math.max(highScore, score);
                state = State.LEVEL_DONE;
                stateTicks = 0;
                return true;
            }
            default -> { }
        }
        if (player.y >= Level.HEIGHT - 1 && !isSupported(player.x, player.y)) {
            die(); // fell out of the map
            return true;
        }
        return false;
    }

    private boolean hitByBoulder() {
        if (state != State.PLAYING) {
            return false;
        }
        for (Boulder c : boulders) {
            if (c.x == player.x && c.y == player.y) {
                die();
                return true;
            }
        }
        return false;
    }

    private void die() {
        state = State.DYING;
        stateTicks = 0;
    }

    // ---------------------------------------------------------------- map queries

    Tile tileAt(int x, int y) {
        if (x < 0 || x >= Level.WIDTH || y < 0 || y >= Level.HEIGHT) {
            return Tile.ROCK; // the edges of the map are solid
        }
        return tiles[y][x];
    }

    boolean isLadder(int x, int y) {
        return tileAt(x, y) == Tile.LADDER;
    }

    /** Rock and pipe walls block movement. */
    boolean isSolid(int x, int y) {
        Tile t = tileAt(x, y);
        return t == Tile.ROCK || t == Tile.WALL || t == Tile.CRUMBLE;
    }

    boolean canEnter(int x, int y) {
        return !isSolid(x, y);
    }

    /** True if something at (x, y) would stand rather than fall. */
    boolean isSupported(int x, int y) {
        if (y + 1 >= Level.HEIGHT) {
            return false;
        }
        Tile below = tileAt(x, y + 1);
        return below == Tile.ROCK || below == Tile.WALL || below == Tile.LADDER || below == Tile.CRUMBLE;
    }

    // ---------------------------------------------------------------- accessors for rendering and tests

    public State state() { return state; }
    public Level level() { return level; }
    public int levelNumber() { return loop * levels.size() + levelIndex + 1; }
    public Tile tile(int x, int y) { return tileAt(x, y); }
    public Player player() { return player; }
    /**
     * Which single-pass floors have gone near the lad (within {@code reach} cells, and a few rows), for telling
     * one state of the level from another. Floors far behind are left out: counting every combination of cells
     * walked and cells jumped over would make a level's states multiply out of control.
     */
    String crumbleKeyNear(int reach) {
        java.util.TreeSet<Integer> near = new java.util.TreeSet<>();
        for (int[] c : crumbled) {
            if (Math.abs(c[0] - player.x) <= reach && Math.abs(c[1] - player.y) <= 4) {
                near.add(c[1] * Level.WIDTH + c[0]);
            }
        }
        return near.toString();
    }
    public List<Boulder> boulders() { return boulders; }
    public int score() { return score; }
    public int lives() { return lives; }
    public int highScore() { return highScore; }
    public int secondsLeft() { return (timeLeftTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND; }
    public long ticks() { return ticks; }
    /** Bursts and sparkles still playing out. */
    public List<Effect> effects() { return effects; }
    /** Ticks since the current level began; the renderer wipes the level in over the first few. */
    public long ticksSinceLevelStart() { return ticks - levelStartTick; }

    // ---------------------------------------------------------------- entities

    /** The player. Fields are package-private so the rules above stay readable. */
    public static final class Player {
        int x;
        int y;
        int dir;            // -1 left, 0 still, 1 right
        int climbing;       // -1 up, 0 not climbing, 1 down
        int wantVert;       // pending ladder request
        boolean wantJump;
        int jumpStep = -1;  // index into JUMP_ARC, or -1 when not jumping
        int jumpDir;

        void reset(int startX, int startY) {
            x = startX;
            y = startY;
            dir = 0;
            climbing = 0;
            wantVert = 0;
            wantJump = false;
            jumpStep = -1;
            jumpDir = 0;
        }

        public int x() { return x; }
        public int y() { return y; }
        public int facing() { return jumpStep >= 0 ? jumpDir : dir; }
        public boolean isClimbing() { return climbing != 0; }
    }

    /** A boulder rolling out of a dispenser. */
    public static final class Boulder {
        int x;
        int y;
        int dir;

        Boulder(int x, int y, int dir) {
            this.x = x;
            this.y = y;
            this.dir = dir;
        }

        public int x() { return x; }
        public int y() { return y; }
    }
}
