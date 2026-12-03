# Ladder

A terminal platform game written in Java with [TamboUI](https://tamboui.dev).
Reach the treasure before time runs out, jumping the rolling boulders and grabbing the loot on the way.

| `--style=modern` | `--style=ascii` |
| --- | --- |
| ![The self-playing demo in the modern style](docs/ladder-modern.gif) | ![The self-playing demo in the green-screen ASCII style](docs/ladder-ascii.gif) |

These are the game's own attract mode, recorded with TamboUI's built-in asciinema recorder.

## Build and run

The quickest way to play, with nothing to clone or build, is [JBang](https://www.jbang.dev):

```sh
jbang ladder@holly-cummins/ladder-tamboui-java
```

From a checkout, `jbang ladder` (or `./ladder.java`) runs it straight from the source.

To build it yourself:

Needs Java 25 and Maven.

```sh
mvn package
java -jar target/ladder-0.1.0-SNAPSHOT.jar
```

For a native executable that starts in milliseconds instead of a JVM warm-up, build with [GraalVM](https://www.graalvm.org) 25:

```sh
mvn -Pnative package
./target/ladder
```

The native build draws its first frame in about 45 ms, against about 210 ms on the JVM.

There are two looks. Press S to switch between them at any time (← → and Tab also work on the title screen), or pick the starting one with `--style`:

| Option | Look |
| --- | --- |
| `--style=ascii` (default) | Plain 7-bit ASCII, green on black like a classic green screen. Works in any terminal. |
| `--style=modern` | Truecolor, Unicode glyphs, textured rock, shimmering treasure and a time gauge. Needs a modern terminal and font. |

Add `--sound` to ring the terminal bell when you lose a lad. Most terminals beep or flash; some bounce the dock icon.

Add `--finite` for a finite game, which is to say a frustrating one. There's no title screen and no instructions: you start on the first level in the modern style (unless you also give `--style`). The game is over as soon as you reach the top of your first ladder. Any key then quits.

In ASCII mode you are the lad, `p` or `q` depending on which way you face, or `g` when still.
You walk on platforms `=`, climb ladders `H`, and jump over rolling boulders `o` to collect minor treasures `&` and reach the main treasure `$`.
Pipes `|` block your way. Spikes `^` and boulders cost a life and restart the level.
A single dash `-` is a floor you can only cross once: it's gone as soon as you step off it.
Landing on a trampoline `.` bounces you off in a random direction.
Boulders pour out of dispensers `V` and are swallowed by stars `*`.

In modern mode you are a cyan `▶` or `◀` depending on which way you face, or `☻` when still or climbing.
Boulders are grey `●`, ladders `╫`, pipes `┃`, spikes `▲`, trampolines `◡` and stars `✺`.
The main treasure is a glinting gold crown `♛`.
Treasure sparkles as you grab it, stars burst as they swallow boulders, and each level wipes in from the top.

The terminal must be at least 82x24.

You start with 4 lads (lives).

## Controls

| Key | Action |
| --- | --- |
| ← → (or A D) | Run. You keep running until you hit something or press another key. In mid-air, steers the jump. |
| ↑ (or W) | Climb up. Press it once, any time before you get there, and you catch the next ladder you reach, even in mid-jump. |
| ↓ | Climb down: like ↑, it waits for the next ladder going down. |
| B | Stop, on the floor or partway up or down a ladder. In mid-air, drop straight down. Also cancels a waiting ↑ or ↓. |
| Space | Jump |
| P | Pause |
| S | Switch style (ASCII or modern), on the title screen or mid-game |
| Q / Esc | Quit |

On the title screen you can also click a style name to switch to it, or click "Press space to start".
Clicking during the demo hands the controls back. Elsewhere the game leaves the mouse to your terminal, so links open and text can be selected as usual.

One press is enough: there's no need to hold keys down or mash them, and letting go changes nothing.
A how-to-play screen says so before your first game.

Ladders only catch you when you ask: run or jump past an `H` without pressing ↑ or ↓ and you go straight through.
Press ↑ or ↓ while running, jumping or just before you land, and the lad catches the next ladder it lines up with.
A jump follows a fixed arc, but you can steer it with ← → or stop going sideways with B.
That's how you reach a ladder that doesn't come down to the floor.

Cheat: on the title screen, press a number to start on that level instead of the first.

Leave the title screen alone for 10 seconds (or start with `--demo`) and the lad plays a level by himself, like an arcade attract mode.
The route comes from the same search the tests use to prove every level can be finished. Press any key to take over.

## Levels

Levels are plain text files in `src/main/resources/levels/`, listed in order in `index.txt`.
Each is 80x20 below a short header:

```
name: Morning Cup
time: 90      # seconds on the clock
boulders: 4    # most boulders at once
spawn: 60     # average ticks between boulders (16 ticks a second)
---
<map>
```

Two optional header lines: `sign: vertical` stacks the name's letters downwards from the `[` instead of laying it across,
and `map: 01.txt` (with no `---` or map of its own) replays another level's layout, which is how the later levels
repeat the early ones with a shorter clock and more boulders.

| Map char | Meaning |
| --- | --- |
| `#` | Rock |
| `H` | Ladder: from the lower standing row, through the floor above, to the standing row above that |
| `\|` | Pipe wall: blocks movement like rock. A one-high pipe is an easy jump; two high needs a perfectly timed running jump. |
| `&` | Treasure |
| `E` | Exit lift |
| `v` | Boulder dispenser. On a floor, put a `\|` pipe on one side and boulders roll out the other. In mid-air it has no pipe and just drops them. After that boulders only follow gravity and momentum. |
| `*` | Star that swallows boulders |
| `^` | Spikes (deadly). Good on top of pipes, or under gaps to punish a fall. |
| `-` | Single-pass floor: solid until you step off it, then gone until you lose a life. Put something nasty underneath, or a box with a `E` in it. |
| `.` | Trampoline: landing on it bounces you in a random direction. Put them in pairs, either side of a gap in the floor. |
| `@` | Player start |
| `[` | Left end of the sign showing the level name (or the top, for `sign: vertical`). It hangs on chains from whatever is above it. |

A ceiling right above the floor means no jumping at all, so mind the boulders. Pipes three high can't be jumped either.

Every level in `index.txt` is checked by `LevelSolverTest`, which searches all inputs (with boulders off) to prove the level can be finished in time.
