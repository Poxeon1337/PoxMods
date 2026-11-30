package dev.pox.poxhotbar.editor;

import net.minecraft.client.gui.DrawContext;

/** Tiny pixel icons, drawn with fills so they stay crisp at every GUI scale. */
public final class Icons {
    private Icons() {
    }

    public static final String[] CLOSE = {
            "#.....#",
            ".#...#.",
            "..#.#..",
            "...#...",
            "..#.#..",
            ".#...#.",
            "#.....#"};

    public static final String[] EYE = {
            "...#####...",
            ".##.....##.",
            "#....#....#",
            "#...###...#",
            "#....#....#",
            ".##.....##.",
            "...#####..."};

    public static final String[] PENCIL = {
            "......##.",
            ".....#..#",
            "....#..#.",
            "...#..#..",
            "..#..#...",
            ".#..#....",
            "#..#.....",
            "##.......",
            "###......"};

    public static final String[] GEAR = {
            "...#.#...",
            ".#######.",
            ".##...##.",
            "##.....##",
            ".#.....#.",
            "##.....##",
            ".##...##.",
            ".#######.",
            "...#.#..."};

    public static final String[] FILTER = {
            "#########",
            ".#######.",
            "..#####..",
            "...###...",
            "...###...",
            "...###...",
            "...##...."};

    public static final String[] ARROW_LEFT = {
            "...#",
            "..#.",
            ".#..",
            "#...",
            ".#..",
            "..#.",
            "...#"};

    public static final String[] ARROW_RIGHT = {
            "#...",
            ".#..",
            "..#.",
            "...#",
            "..#.",
            ".#..",
            "#..."};

    public static final String[] TRI_RIGHT = {
            "#..",
            "##.",
            "###",
            "##.",
            "#.."};

    public static final String[] TRI_DOWN = {
            "#####",
            ".###.",
            "..#.."};

    public static final String[] CHECK = {
            "......#",
            ".....#.",
            "#...#..",
            ".#.#...",
            "..#...."};

    public static final String[] PLUS = {
            "..#..",
            "..#..",
            "#####",
            "..#..",
            "..#.."};

    public static final String[] SMALL_X = {
            "#...#",
            ".#.#.",
            "..#..",
            ".#.#.",
            "#...#"};

    public static final String[] EYE_OFF = {
            "#..#####...",
            ".##.....##.",
            "#..#.#....#",
            "#...###...#",
            "#....#.#..#",
            ".##.....##.",
            "...#####..#"};

    /** Four-way arrows: move HUD elements. */
    public static final String[] MOVE = {
            "....#....",
            "...###...",
            "....#....",
            ".#..#..#.",
            "#########",
            ".#..#..#.",
            "....#....",
            "...###...",
            "....#...."};

    public static final String[] UNDO = {
            "..#....",
            ".##....",
            "#######",
            ".##...#",
            "..#...#",
            "......#",
            "..####."};

    public static int width(String[] icon) {
        return icon[0].length();
    }

    public static int height(String[] icon) {
        return icon.length;
    }

    public static void draw(DrawContext ctx, String[] icon, int x, int y, int argb) {
        for (int row = 0; row < icon.length; row++) {
            String line = icon[row];
            int col = 0;
            while (col < line.length()) {
                if (line.charAt(col) != '#') {
                    col++;
                    continue;
                }
                int start = col;
                while (col < line.length() && line.charAt(col) == '#') {
                    col++;
                }
                ctx.fill(x + start, y + row, x + col, y + row + 1, argb);
            }
        }
    }

    public static void drawCentered(DrawContext ctx, String[] icon, int cx, int cy, int argb) {
        draw(ctx, icon, cx - width(icon) / 2, cy - height(icon) / 2, argb);
    }
}
