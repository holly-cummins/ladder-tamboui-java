package dev.holly.ladder;

/** The static contents of one map cell. */
public enum Tile {
    EMPTY,
    ROCK,
    LADDER,
    TREASURE,
    EXIT,
    DISPENSER,
    PIT,
    SPIKES,
    WALL,
    TRAMPOLINE,
    /** A single-pass floor: solid until the lad steps off it, then gone for the rest of the life. */
    CRUMBLE;

    static Tile fromMapChar(char c) {
        return switch (c) {
            case '#' -> ROCK;
            case 'H' -> LADDER;
            case '|' -> WALL;
            case '&' -> TREASURE;
            case 'E' -> EXIT;
            case 'v' -> DISPENSER;
            case '*' -> PIT;
            case '^' -> SPIKES;
            case '.' -> TRAMPOLINE;
            case '-' -> CRUMBLE;
            default -> EMPTY;
        };
    }
}
