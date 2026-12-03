package dev.holly.ladder;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Random;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.TuiRunner;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.ResizeEvent;
import dev.tamboui.tui.event.TickEvent;

/** Wires the game to the terminal: TamboUI's TuiRunner supplies ticks, keys and redraws. */
public final class Main {

    private static final String USAGE = """
            Usage: ladder [--style=ascii|modern] [--sound] [--demo] [--finite]

              --style=ascii   green-screen ASCII; works anywhere (default)
              --style=modern  truecolor, Unicode glyphs and animation
              --sound         ring the terminal bell when you lose a lad
              --demo          start the self-playing demo straight away
              --finite        a finite game: straight in, and over all too soon (modern unless --style)

            You can also switch style at any time with s, or on the title screen with the arrow keys or Tab.
            """;

    /** Begin a synchronized update, then switch to the alternate screen: see {@link #run()}. */
    private static final String HOLD_DISPLAY_AND_ENTER_ALTERNATE_SCREEN = "\u001b[?2026h\u001b[?1049h";
    private static final String BELL = "\u0007";
    /** Big enough for any screen; the warm-up draws are never seen. */
    private static final Rect WARM_UP_AREA = new Rect(0, 0, 80, 30);
    private static final int WARM_UP_DRAWS = 20;

    private final List<Level> levels = Level.loadAll();
    private final Game game = new Game(levels, new Random());
    private final AttractMode attract = new AttractMode(levels);
    private final Renderer renderer;
    private final boolean sound;
    private Game.State lastState;
    private String windowTitle = "";
    private boolean mouseCaptured;

    /** What the command line asked for. */
    record Options(Theme theme, boolean sound, boolean demo, boolean finite) {}

    private Main(Options options) {
        this.renderer = new Renderer(options.theme());
        this.sound = options.sound();
        if (options.finite()) {
            game.startFinite();
        } else if (options.demo()) {
            attract.startSoon();
        }
    }

    public static void main(String[] args) throws Exception {
        Options options;
        try {
            options = parseArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.print(USAGE);
            System.exit(2);
            return;
        }
        if (options == null) {
            System.out.print(USAGE);
            return;
        }
        new Main(options).run();
    }

    /** Returns the chosen options, or null if help was asked for. */
    static Options parseArgs(String[] args) {
        String style = null;
        boolean sound = false;
        boolean demo = false;
        boolean finite = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("-h") || arg.equals("--help")) {
                return null;
            } else if (arg.startsWith("--style=")) {
                style = arg.substring("--style=".length());
            } else if (arg.equals("--style") && i + 1 < args.length) {
                style = args[++i];
            } else if (arg.equals("--sound")) {
                sound = true;
            } else if (arg.equals("--demo")) {
                demo = true;
            } else if (arg.equals("--finite")) {
                finite = true;
            } else {
                throw new IllegalArgumentException("Unknown option '" + arg + "'.");
            }
        }
        if (style == null) {
            style = finite ? "modern" : "ascii";
        }
        return new Options(Theme.named(style), sound, demo, finite);
    }

    private void run() throws Exception {
        warmUp();
        TuiConfig config = TuiConfig.builder()
                .tickRate(Duration.ofMillis(1000 / Game.TICKS_PER_SECOND))
                .alternateScreen(false) // switched below, in the same write as the first frame
                .build();
        try (TuiRunner tui = TuiRunner.create(config)) {
            // Switching to the alternate screen shows it blank (or, in some terminals, with the last
            // run's picture) until the first frame arrives. Begin a synchronized update first, so the
            // terminal holds the display until the title is complete; the frame's own end-of-update
            // releases it. Terminals without synchronized output just ignore it.
            tui.backend().writeRaw(HOLD_DISPLAY_AND_ENTER_ALTERNATE_SCREEN);
            updateWindowTitle(tui);
            tui.draw(this::draw);
            try {
                tui.run(this::handle, this::draw);
            } finally {
                captureMouse(tui, false);
                tui.backend().leaveAlternateScreen();
            }
        }
    }

    /**
     * Draws the title a few times off-screen before taking over the terminal, so the classes and code
     * behind the first frame are loaded and warm, and it appears the moment the screen switches.
     */
    private void warmUp() {
        Buffer buffer = Buffer.empty(WARM_UP_AREA);
        for (int i = 0; i < WARM_UP_DRAWS; i++) {
            renderer.draw(Frame.forTesting(buffer), game);
        }
    }

    private void draw(Frame frame) {
        if (attract.running()) {
            renderer.draw(frame, attract.game(), " DEMO   press any key to play");
        } else if (game.state() == Game.State.TITLE && attract.showQuiche()) {
            renderer.draw(frame, game, " You eat quiche!");
        } else {
            renderer.draw(frame, game);
        }
    }

    private boolean handle(Event event, TuiRunner runner) {
        boolean redraw = react(event, runner);
        ringOnLosingALad(runner);
        updateWindowTitle(runner);
        captureMouse(runner, attract.running() || game.state() == Game.State.TITLE);
        return redraw;
    }

    /** With --sound, the terminal bell rings as a lad is lost (not in the demo, which isn't yours to lose). */
    private void ringOnLosingALad(TuiRunner tui) {
        Game.State state = game.state();
        if (sound && state == Game.State.DYING && lastState != Game.State.DYING) {
            try {
                tui.backend().writeRaw(BELL);
                tui.backend().flush();
            } catch (IOException e) {
                // no bell, then
            }
        }
        lastState = state;
    }

    /**
     * Mouse clicks only do something on the title screen and in the demo. Everywhere else the terminal
     * keeps the mouse, so links on the how-to screen open and text can be selected as usual.
     */
    private void captureMouse(TuiRunner tui, boolean capture) {
        if (capture == mouseCaptured) {
            return;
        }
        mouseCaptured = capture;
        try {
            if (capture) {
                tui.backend().enableMouseCapture();
            } else {
                tui.backend().disableMouseCapture();
            }
            tui.backend().flush();
        } catch (IOException e) {
            // no mouse, then; the keyboard still works
        }
    }

    /** A click on the title screen picks a style or starts; in the demo it hands back the controls. */
    private boolean click(MouseEvent mouse) {
        if (!mouse.isPress() || !mouse.isLeftButton()) {
            return false;
        }
        attract.resetIdle();
        if (attract.running()) {
            attract.stop();
            return true;
        }
        if (game.state() != Game.State.TITLE) {
            return false;
        }
        String action = renderer.clickAt(mouse.x(), mouse.y());
        if (action == null) {
            return false;
        }
        if (action.equals("start")) {
            game.confirm();
        } else if (action.startsWith("style:")) {
            renderer.selectTheme(action.substring("style:".length()));
        }
        return true;
    }

    /** Names what's on screen in the terminal's title bar; the terminal's own title comes back on exit. */
    private void updateWindowTitle(TuiRunner tui) {
        String title;
        if (attract.running()) {
            title = "Ladder · demo";
        } else if (game.level() == null || game.state() == Game.State.TITLE || game.state() == Game.State.HOW_TO_PLAY) {
            title = "Ladder";
        } else {
            title = "Ladder · " + game.level().name();
        }
        if (!title.equals(windowTitle)) {
            windowTitle = title;
            tui.setWindowTitle(title);
        }
    }

    private boolean react(Event event, TuiRunner runner) {
        return switch (event) {
            case TickEvent tick -> tick();
            case MouseEvent mouse -> click(mouse);
            case KeyEvent key -> key(key, runner);
            case ResizeEvent resize -> true;
            default -> false;
        };
    }

    private boolean tick() {
        if (attract.running()) {
            attract.tick();
        } else {
            game.tick();
            if (game.state() == Game.State.TITLE) {
                attract.idleTick();
            } else {
                attract.resetIdle();
            }
        }
        return true;
    }

    /** Keys that mean the same thing everywhere come first; the rest depend on the screen. */
    private boolean key(KeyEvent key, TuiRunner runner) {
        if (key.isQuit() || key.isKey(KeyCode.ESCAPE)) {
            runner.quit();
            return false;
        }
        if (key.isRelease()) {
            return false; // one press is enough: letting go of a key changes nothing
        }
        attract.resetIdle();
        if (game.state() == Game.State.THE_END) {
            runner.quit(); // that's all there is
            return false;
        }
        if (key.isCharIgnoreCase('s')) {
            renderer.cycleTheme(1);
        } else if (attract.running()) {
            attract.stop(); // any other key ends the demo, back to the title
        } else {
            switch (game.state()) {
                case TITLE -> titleKey(key);
                case HOW_TO_PLAY -> howToPlayKey(key);
                default -> playKey(key);
            }
        }
        return true;
    }

    private void titleKey(KeyEvent key) {
        if (cheatKey(key)) {
            return;
        }
        if (isLeft(key)) {
            renderer.cycleTheme(-1);
        } else if (isRight(key) || key.isKey(KeyCode.TAB)) {
            renderer.cycleTheme(1);
        } else {
            playKey(key); // space starts the game
        }
    }

    private void howToPlayKey(KeyEvent key) {
        if (!cheatKey(key)) {
            game.confirm(); // any key starts the game
        }
    }

    /** Cheat: a number key starts on that level. Returns true if it was one. */
    private boolean cheatKey(KeyEvent key) {
        for (char c = '1'; c <= '9'; c++) {
            if (key.isChar(c)) {
                game.cheatToLevel(c - '0');
                return true;
            }
        }
        return false;
    }

    private void playKey(KeyEvent key) {
        if (isLeft(key)) {
            game.left();
        } else if (isRight(key)) {
            game.right();
        } else if (key.isKey(KeyCode.UP) || key.isCharIgnoreCase('w')) {
            game.up();
        } else if (key.isKey(KeyCode.DOWN)) {
            game.down();
        } else if (key.isCharIgnoreCase('b')) {
            game.stop();
        } else if (key.isChar(' ') || key.isKey(KeyCode.ENTER)) {
            game.confirm();
        } else if (key.isCharIgnoreCase('p')) {
            game.togglePause();
        }
    }

    private static boolean isLeft(KeyEvent key) {
        return key.isKey(KeyCode.LEFT) || key.isCharIgnoreCase('a');
    }

    private static boolean isRight(KeyEvent key) {
        return key.isKey(KeyCode.RIGHT) || key.isCharIgnoreCase('d');
    }
}
