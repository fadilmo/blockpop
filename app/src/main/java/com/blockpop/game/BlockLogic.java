package com.blockpop.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Pure game logic for BlockPop: 8x8 board, place polyomino pieces, clear full rows/columns. */
public final class BlockLogic {
    public static final int SIZE = 8;

    /** Each shape is a list of {x,y} cells with (0,0) at its bounding-box origin. */
    public static final int[][][] SHAPES = {
            {{0,0}},
            {{0,0},{1,0}},
            {{0,0},{0,1}},
            {{0,0},{1,0},{2,0}},
            {{0,0},{0,1},{0,2}},
            {{0,0},{1,0},{2,0},{3,0}},
            {{0,0},{0,1},{0,2},{0,3}},
            {{0,0},{1,0},{2,0},{3,0},{4,0}},
            {{0,0},{0,1},{0,2},{0,3},{0,4}},
            {{0,0},{1,0},{0,1},{1,1}},
            {{0,0},{1,0},{2,0},{0,1},{1,1},{2,1}},
            {{0,0},{0,1},{0,2},{1,0},{1,1},{1,2}},
            {{0,0},{1,0},{2,0},{0,1},{1,1},{2,1},{0,2},{1,2},{2,2}},
            // small L corners (2x2 missing one), 4 rotations
            {{0,0},{0,1},{1,1}},
            {{1,0},{0,1},{1,1}},
            {{0,0},{1,0},{0,1}},
            {{0,0},{1,0},{1,1}},
            // big L corners (3x3), 4 rotations
            {{0,0},{0,1},{0,2},{1,2},{2,2}},
            {{0,0},{1,0},{2,0},{0,1},{0,2}},
            {{0,0},{1,0},{2,0},{2,1},{2,2}},
            {{2,0},{2,1},{0,2},{1,2},{2,2}},
            // T shapes, 4 rotations
            {{0,0},{1,0},{2,0},{1,1}},
            {{1,0},{1,1},{1,2},{0,1}},
            {{1,0},{0,1},{1,1},{2,1}},
            {{0,0},{0,1},{0,2},{1,1}},
            // S / Z, horizontal and vertical
            {{1,0},{2,0},{0,1},{1,1}},
            {{0,0},{1,0},{1,1},{2,1}},
            {{0,0},{0,1},{1,1},{1,2}},
            {{1,0},{1,1},{0,1},{0,2}},
            // plus
            {{1,0},{0,1},{1,1},{2,1},{1,2}},
            // U shape
            {{0,0},{2,0},{0,1},{1,1},{2,1}},
            // 3-long with a bump
            {{0,0},{1,0},{2,0},{1,1}},
            {{0,0},{0,1},{0,2},{1,1}},
    };

    public static final int COLOR_COUNT = 8;

    public static class Piece {
        public int shapeIdx;
        public int color;
        public boolean used;
        public Piece(int shapeIdx, int color) { this.shapeIdx = shapeIdx; this.color = color; this.used = false; }
        public int[][] cells() { return SHAPES[shapeIdx]; }
        public int width() { int w = 0; for (int[] c : cells()) w = Math.max(w, c[0] + 1); return w; }
        public int height() { int h = 0; for (int[] c : cells()) h = Math.max(h, c[1] + 1); return h; }
    }

    private final int[][] board = new int[SIZE][SIZE];
    private final Piece[] tray = new Piece[3];
    private final Random rnd = new Random();
    private int score;
    private int streak;
    private final List<int[]> lastCleared = new ArrayList<>();
    private int lastLinesCleared;

    public int[][] board() { return board; }
    public Piece[] tray() { return tray; }
    public int score() { return score; }
    public void setScore(int v) { score = v; }
    public int streak() { return streak; }
    public void setStreak(int v) { streak = v; }
    public List<int[]> lastCleared() { return lastCleared; }
    public int lastLinesCleared() { return lastLinesCleared; }

    public void newGame() {
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) board[y][x] = 0;
        score = 0; streak = 0; lastCleared.clear(); lastLinesCleared = 0;
        refillTray();
    }

    public void refillTray() {
        for (int i = 0; i < 3; i++) {
            tray[i] = new Piece(rnd.nextInt(SHAPES.length), 1 + rnd.nextInt(COLOR_COUNT));
        }
    }

    public boolean canPlace(int shapeIdx, int bx, int by) {
        for (int[] c : SHAPES[shapeIdx]) {
            int x = bx + c[0], y = by + c[1];
            if (x < 0 || x >= SIZE || y < 0 || y >= SIZE) return false;
            if (board[y][x] != 0) return false;
        }
        return true;
    }

    public boolean fitsAnywhere(Piece piece) {
        if (piece == null || piece.used) return false;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (canPlace(piece.shapeIdx, x, y)) return true;
            }
        }
        return false;
    }

    public boolean isGameOver() {
        for (Piece p : tray) if (fitsAnywhere(p)) return false;
        return true;
    }

    public boolean allTrayUsed() {
        for (Piece p : tray) if (p != null && !p.used) return false;
        return true;
    }

    /** Cells (encoded y*SIZE+x) that would complete a full line if the shape were placed at bx,by. */
    public Set<Integer> wouldClearCells(int shapeIdx, int bx, int by) {
        Set<Integer> out = new HashSet<>();
        int[][] copy = new int[SIZE][SIZE];
        for (int y = 0; y < SIZE; y++) System.arraycopy(board[y], 0, copy[y], 0, SIZE);
        for (int[] c : SHAPES[shapeIdx]) copy[by + c[1]][bx + c[0]] = 1;
        for (int y = 0; y < SIZE; y++) {
            boolean full = true;
            for (int x = 0; x < SIZE; x++) if (copy[y][x] == 0) { full = false; break; }
            if (full) for (int x = 0; x < SIZE; x++) out.add(y * SIZE + x);
        }
        for (int x = 0; x < SIZE; x++) {
            boolean full = true;
            for (int y = 0; y < SIZE; y++) if (copy[y][x] == 0) { full = false; break; }
            if (full) for (int y = 0; y < SIZE; y++) out.add(y * SIZE + x);
        }
        return out;
    }

    /** Places tray piece; returns points earned, or -1 if illegal. Refills tray when empty. */
    public int place(int trayIdx, int bx, int by) {
        if (trayIdx < 0 || trayIdx >= tray.length) return -1;
        Piece piece = tray[trayIdx];
        if (piece == null || piece.used) return -1;
        if (!canPlace(piece.shapeIdx, bx, by)) return -1;
        for (int[] c : piece.cells()) board[by + c[1]][bx + c[0]] = piece.color;
        piece.used = true;
        int points = piece.cells().length;
        lastCleared.clear();
        lastLinesCleared = clearFullLines();
        if (lastLinesCleared > 0) {
            streak++;
            points += lastLinesCleared * 10 + Math.max(0, streak - 1) * 5;
        } else {
            streak = 0;
        }
        score += points;
        if (allTrayUsed()) refillTray();
        return points;
    }

    private int clearFullLines() {
        Set<Integer> toClear = new HashSet<>();
        int lines = 0;
        for (int y = 0; y < SIZE; y++) {
            boolean full = true;
            for (int x = 0; x < SIZE; x++) if (board[y][x] == 0) { full = false; break; }
            if (full) { lines++; for (int x = 0; x < SIZE; x++) toClear.add(y * SIZE + x); }
        }
        for (int x = 0; x < SIZE; x++) {
            boolean full = true;
            for (int y = 0; y < SIZE; y++) if (board[y][x] == 0) { full = false; break; }
            if (full) { lines++; for (int y = 0; y < SIZE; y++) toClear.add(y * SIZE + x); }
        }
        for (int code : toClear) {
            int x = code % SIZE, y = code / SIZE;
            lastCleared.add(new int[]{x, y, board[y][x]});
            board[y][x] = 0;
        }
        return lines;
    }
}
