package dev.holly.ladder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.tamboui.layout.Constraint;
import dev.tamboui.layout.Layout;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;
import dev.tamboui.terminal.Frame;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.widgets.block.Block;
import dev.tamboui.widgets.block.Title;
import dev.tamboui.widgets.paragraph.Paragraph;

/** Draws a {@link Game} into a TamboUI frame, using a {@link Theme} for how things look. */
public final class Renderer {

    private static final int FIELD_W = Level.WIDTH + 2;   // plus border
    private static final int FIELD_H = Level.HEIGHT + 2;

    static final String PROJECT_URL = "https://github.com/holly-cummins/ladder-tamboui-java";
    static final String TAMBOUI_URL = "https://tamboui.dev";
    private static final String START_TEXT = "Press space to start";

    /** The key to the map on the title screen is laid out in this many columns, to leave room for the title. */
    private static final int LEGEND_COLUMNS = 3;
    /** A banner is its text plus a border and a space either side of it. */
    private static final int BANNER_PADDING = 6;
    private static final int BANNER_HEIGHT = 3;
    /** The end screens put their first line this many rows above the middle of the field. */
    private static final int END_TEXT_RISE = 3;
    private static final int HOW_TO_PLAY_TOP_MARGIN = 2;
    /** How long a star's burst takes to spread by a cell, and a sparkle to rise by one. */
    private static final int SWALLOW_TICKS_PER_CELL = 3;
    private static final int SPARKLE_TICKS_PER_ROW = 4;
    /** Where a swallowed boulder's burst flies, as (dx, dy) multipliers of how far it has spread. */
    private static final int[][] BURST_DIRECTIONS = {{-1, 0}, {1, 0}, {-1, -1}, {1, -1}, {0, -1}};

    private Theme theme;

    /** Something on screen that does something when clicked: a style name, or the start line. */
    record ClickTarget(int x, int y, int width, String action) {
        boolean contains(int cx, int cy) {
            return cy == y && cx >= x && cx < x + width;
        }
    }

    /** Where the clickable things were on the last frame drawn. */
    private final List<ClickTarget> targets = new ArrayList<>();

    public Renderer(Theme theme) {
        this.theme = theme;
    }

    public Theme theme() {
        return theme;
    }

    /** Switches to the named style, one of {@link Theme#NAMES}. */
    public void selectTheme(String name) {
        theme = Theme.named(name);
    }

    /**
     * What a click at screen position (x, y) does on the last frame drawn: {@code "style:<name>"},
     * {@code "start"}, or null for nothing.
     */
    public String clickAt(int x, int y) {
        for (ClickTarget t : targets) {
            if (t.contains(x, y)) {
                return t.action();
            }
        }
        return null;
    }

    List<ClickTarget> clickTargets() {
        return targets;
    }

    /** Moves to the next (+1) or previous (-1) style in {@link Theme#NAMES}, wrapping round. */
    public void cycleTheme(int step) {
        int i = Theme.NAMES.indexOf(theme.name());
        theme = Theme.named(Theme.NAMES.get(Math.floorMod(i + step, Theme.NAMES.size())));
    }

    public void draw(Frame frame, Game game) {
        draw(frame, game, null);
    }

    /** Draws the game, with {@code bottomText} (if not null) in place of the usual help line. */
    public void draw(Frame frame, Game game, String bottomText) {
        Rect area = frame.area();
        targets.clear();
        frame.renderWidget(Block.builder().style(theme.screen()).build(), area);
        int totalH = FIELD_H + 2; // plus the info and help lines
        if (area.width() < FIELD_W || area.height() < totalH) {
            frame.renderWidget(Paragraph.builder()
                    .text(Text.from(
                            Line.from("Ladder needs a terminal of at least " + FIELD_W + "x" + totalH + "."),
                            Line.from("This one is " + area.width() + "x" + area.height() + ". Press q to quit.")))
                    .build(), area);
            return;
        }

        Rect column = centre(area, FIELD_W, totalH);
        List<Rect> rows = Layout.vertical()
                .constraints(Constraint.length(FIELD_H), Constraint.length(1), Constraint.length(1))
                .split(column);

        Block.Builder frameBuilder = theme.fieldFrame()
                .title(Title.from(Line.from(Span.styled(" LADDER ", theme.value().hyperlink(PROJECT_URL)))).centered());
        Line footer = theme.fieldFooter(game);
        if (footer != null) {
            frameBuilder.titleBottom(Title.from(footer).centered());
        }
        Block block = frameBuilder.build();

        if (game.state() == Game.State.TITLE) {
            Text title = titleText(game);
            frame.renderWidget(Paragraph.builder().text(title).block(block).centered().build(), rows.get(0));
            recordTitleTargets(title, rows.get(0));
        } else if (game.state() == Game.State.HOW_TO_PLAY) {
            frame.renderWidget(Paragraph.builder().text(howToPlayText()).block(block).build(), rows.get(0));
        } else if (game.state() == Game.State.GAME_OVER || game.state() == Game.State.THE_END) {
            frame.renderWidget(Paragraph.builder().text(endText(game)).block(block).centered().build(), rows.get(0));
        } else {
            frame.renderWidget(Paragraph.builder().text(field(game)).block(block).build(), rows.get(0));
            String banner = banner(game);
            if (banner != null) {
                drawBanner(frame, rows.get(0), banner);
            }
        }
        frame.renderWidget(Paragraph.from(theme.infoLine(game)), rows.get(1));
        Line bottom = bottomText != null
                ? Line.styled(bottomText, theme.accent())
                : Line.styled(theme.helpText(game), theme.label());
        frame.renderWidget(Paragraph.from(bottom), rows.get(2));
    }

    /** Notes where the style names and the start line landed, for {@link #clickAt}. */
    private void recordTitleTargets(Text title, Rect field) {
        int innerX = field.x() + 1;
        int innerY = field.y() + 1;
        int innerW = field.width() - 2;
        List<Line> lines = title.lines();
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            int x = innerX + (innerW - line.width()) / 2;
            int y = innerY + i;
            if (line.spans().size() > 1 && line.spans().get(0).content().equals("Style:")) {
                x += line.spans().get(0).width();
                for (int s = 1; s < line.spans().size(); s++) {
                    Span span = line.spans().get(s);
                    targets.add(new ClickTarget(x, y, span.width(), "style:" + Theme.NAMES.get(s - 1)));
                    x += span.width();
                }
            } else if (line.spans().size() == 1 && line.spans().get(0).content().equals(START_TEXT)) {
                targets.add(new ClickTarget(x, y, line.width(), "start"));
            }
        }
    }

    private static Rect centre(Rect area, int w, int h) {
        return new Rect(area.x() + (area.width() - w) / 2, area.y() + (area.height() - h) / 2, w, h);
    }

    private String banner(Game game) {
        return switch (game.state()) {
            case PAUSED -> "PAUSED";
            case DYING -> game.secondsLeft() <= 0 && game.lives() > 0 ? theme.outOfTimeBanner() : null;
            case LEVEL_DONE -> "LEVEL CLEAR";
            default -> null;
        };
    }

    private void drawBanner(Frame frame, Rect field, String text) {
        int w = text.length() + BANNER_PADDING;
        Rect r = centre(field, w, BANNER_HEIGHT);
        frame.renderWidget(Paragraph.builder()
                .text(Text.from(Line.from(Span.styled(text, theme.value()))))
                .centered()
                .block(theme.bannerFrame().build())
                .build(), r);
    }

    Text titleText(Game game) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.empty());
        lines.addAll(theme.titleArt(game.ticks()));
        lines.add(Line.empty());
        for (String s : theme.blurb()) {
            lines.add(Line.styled(s, theme.plain()));
        }
        lines.add(Line.empty());
        lines.addAll(legend());
        lines.add(Line.empty());
        lines.add(styleSwitcher());
        lines.add(Line.styled(START_TEXT, theme.accent()));
        return Text.from(lines);
    }

    /**
     * The screen after the last lad is lost, or, in a finite game, after the first ladder. The finite one is
     * deliberately bare: no score, no next level, no way to play again.
     */
    Text endText(Game game) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < FIELD_H / 2 - END_TEXT_RISE; i++) {
            lines.add(Line.empty());
        }
        if (game.state() == Game.State.THE_END) {
            lines.add(Line.styled("Level completed. The end.", theme.plain()));
        } else {
            lines.add(Line.styled("GAME OVER", theme.value()));
            lines.add(Line.empty());
            lines.add(Line.styled("Not bad for a young lad.", theme.accent()));
            lines.add(Line.empty());
            lines.add(Line.from(Span.styled("Score ", theme.label()), Span.styled(String.valueOf(game.score()), theme.value()),
                    Span.styled("   Best ", theme.label()), Span.styled(String.valueOf(game.highScore()), theme.value())));
        }
        return Text.from(lines);
    }

    /** Shown once, between the title and the first game: one press of a key is all it takes. */
    Text howToPlayText() {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < HOW_TO_PLAY_TOP_MARGIN; i++) {
            lines.add(Line.empty());
        }
        lines.add(Line.styled("  HOW TO PLAY", theme.value()));
        lines.add(Line.empty());
        lines.add(Line.styled("  One press is enough: no need to hold or mash keys.", theme.accent()));
        lines.add(Line.styled("  The lad remembers what you asked for and gets on with it.", theme.accent()));
        lines.add(Line.empty());
        String[][] keys = {
                {theme.leftRightKeys(), "Run. You keep going until you hit something."},
                {"b", "Stop."},
                {theme.upDownKeys(), "Climb. Press it early, while running or jumping:"},
                {"", "you catch the next ladder you reach."},
                {theme.jumpKey(), "Jump. Over boulders, gaps and low pipes."},
                {"", "In mid-air, steer or stop with " + theme.leftRightKeys() + " and b."},
                {"p", "Pause.     s  Switch style.     q  Quit."},
        };
        for (String[] k : keys) {
            lines.add(Line.from(
                    Span.styled(String.format("  %-6s ", k[0]), theme.value()),
                    Span.styled(k[1], theme.plain())));
        }
        lines.add(Line.empty());
        lines.add(Line.styled("  Press any key to start", theme.accent()));
        lines.add(Line.empty());
        lines.add(link("  Made with ", TAMBOUI_URL));
        lines.add(link("  Source    ", PROJECT_URL));
        return Text.from(lines);
    }

    /** A label and a clickable link, in terminals that support OSC 8 hyperlinks. */
    private Line link(String label, String url) {
        String href = url.startsWith("http") ? url : "https://" + url;
        return Line.from(
                Span.styled(label, theme.label()),
                Span.styled(url.replace("https://", ""), theme.value().hyperlink(href).underlined()));
    }

    /** The key to the map, in three columns so the big title fits. */
    private List<Line> legend() {
        List<Theme.LegendEntry> entries = theme.legend();
        int columns = LEGEND_COLUMNS;
        int rows = (entries.size() + columns - 1) / columns;
        int[] widths = new int[columns];
        for (int i = 0; i < entries.size(); i++) {
            widths[i / rows] = Math.max(widths[i / rows], entries.get(i).meaning().length());
        }
        List<Line> lines = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            List<Span> spans = new ArrayList<>();
            for (int col = 0; col < columns; col++) {
                int i = col * rows + row;
                Theme.LegendEntry e = i < entries.size() ? entries.get(i) : null;
                if (col > 0) {
                    spans.add(Span.styled("  ", theme.label()));
                }
                spans.add(e == null ? Span.styled(" ", theme.label()) : Span.styled(e.cell().glyph(), e.cell().style()));
                spans.add(Span.styled(" " + String.format("%-" + widths[col] + "s", e == null ? "" : e.meaning()),
                        theme.label()));
            }
            lines.add(Line.from(spans));
        }
        return lines;
    }

    /** Shows every style with the current one bracketed, e.g. {@code Style: [ascii]  modern}. */
    private Line styleSwitcher() {
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled("Style:", theme.label()));
        for (String name : Theme.NAMES) {
            boolean current = name.equals(theme.name());
            spans.add(Span.styled(current ? " [" + name + "]" : "  " + name + " ", current ? theme.value() : theme.label()));
        }
        return Line.from(spans);
    }

    private Text field(Game game) {
        Theme.Cell[] cells = new Theme.Cell[Level.WIDTH];
        List<Line> lines = new ArrayList<>(Level.HEIGHT);
        for (int y = 0; y < Level.HEIGHT; y++) {
            for (int x = 0; x < Level.WIDTH; x++) {
                cells[x] = theme.tile(game, x, y);
            }
            drawSign(game, cells, y);
            drawEffects(game, cells, y);
            for (Game.Boulder c : game.boulders()) {
                if (c.y() == y && c.x() >= 0 && c.x() < Level.WIDTH) {
                    cells[c.x()] = theme.boulder(game, c);
                }
            }
            Game.Player p = game.player();
            if (p.y() == y) {
                cells[p.x()] = theme.player(game);
            }
            drawCurtain(game, cells, y);
            lines.add(toLine(cells));
        }
        return Text.from(lines);
    }

    /**
     * Bursts fly out of a star as it swallows a boulder, and sparkles rise from picked-up treasure. Particles
     * only show in open air, so they never hide the map.
     */
    private void drawEffects(Game game, Theme.Cell[] cells, int y) {
        for (Game.Effect e : game.effects()) {
            int age = (int) (game.ticks() - e.start());
            List<Point> points = new ArrayList<>();
            switch (e.kind()) {
                case SWALLOW -> {
                    int r = 1 + age / SWALLOW_TICKS_PER_CELL;
                    for (int[] d : BURST_DIRECTIONS) {
                        points.add(new Point(e.x() + d[0] * r, e.y() + d[1] * Math.max(1, r / 2)));
                    }
                }
                case SPARKLE -> {
                    int rise = age / SPARKLE_TICKS_PER_ROW;
                    points.add(new Point(e.x() - 1, e.y() - 1 - rise));
                    points.add(new Point(e.x() + 1, e.y() - 1 - rise));
                    points.add(new Point(e.x(), e.y() - 2 - rise));
                }
            }
            for (Point p : points) {
                if (p.y() == y && p.x() >= 0 && p.x() < Level.WIDTH && game.tile(p.x(), p.y()) == Tile.EMPTY) {
                    cells[p.x()] = theme.particle(e.kind(), age);
                }
            }
        }
    }

    /** A new level wipes in from the top: rows not yet reached are still behind the curtain. */
    private void drawCurtain(Game game, Theme.Cell[] cells, int y) {
        long age = game.ticksSinceLevelStart();
        if (age >= Game.WIPE_TICKS) {
            return;
        }
        int revealed = (int) ((age + 1) * Level.HEIGHT / Game.WIPE_TICKS);
        if (y >= revealed) {
            Arrays.fill(cells, theme.curtain());
        }
    }

    /** Overlays the level-name sign and the chains it hangs from, if the level has one. */
    private void drawSign(Game game, Theme.Cell[] cells, int y) {
        Level level = game.level();
        Level.Sign sign = level.sign();
        if (!sign.exists()) {
            return;
        }
        if (sign.vertical()) {
            drawVerticalSign(game, cells, y);
            return;
        }
        if (y > sign.y()) {
            return;
        }
        Theme.Cell[] face = theme.sign(level.name());
        if (y == sign.y()) {
            for (int i = 0; i < face.length && sign.x() + i < Level.WIDTH; i++) {
                cells[sign.x() + i] = face[i];
            }
            return;
        }
        // Above the sign: chains run up from both ends until they meet something to hang from.
        for (int x : new int[] {sign.x() + 1, sign.x() + face.length - 2}) {
            if (x < Level.WIDTH && chainReaches(game, x, y, sign.y())) {
                cells[x] = theme.chain();
            }
        }
    }

    /** A name stacked one letter per row, hanging from a single chain above its first letter. */
    private void drawVerticalSign(Game game, Theme.Cell[] cells, int y) {
        Level.Sign sign = game.level().sign();
        Theme.Cell[] letters = theme.verticalSign(game.level().name());
        int row = y - sign.y();
        if (row >= 0 && row < letters.length) {
            cells[sign.x()] = letters[row];
        } else if (row < 0 && chainReaches(game, sign.x(), y, sign.y())) {
            cells[sign.x()] = theme.chain();
        }
    }

    private static boolean chainReaches(Game game, int x, int y, int signY) {
        for (int yy = y; yy < signY; yy++) {
            if (game.tile(x, yy) != Tile.EMPTY) {
                return false;
            }
        }
        return true;
    }

    /** Merges runs of same-styled cells into single spans. */
    private static Line toLine(Theme.Cell[] cells) {
        List<Span> spans = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        Style current = cells[0].style();
        for (Theme.Cell cell : cells) {
            if (!cell.style().equals(current)) {
                spans.add(Span.styled(run.toString(), current));
                run.setLength(0);
                current = cell.style();
            }
            run.append(cell.glyph());
        }
        spans.add(Span.styled(run.toString(), current));
        return Line.from(spans);
    }
}
