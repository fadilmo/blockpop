package com.blockpop.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Canvas-rendered BlockPop board: drag & drop pieces, ghost preview, line clears, combo banners, particles. */
public final class GameView extends View {
    public Runnable onSettingsRequest;

    private final BlockLogic logic = new BlockLogic();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int W, H;
    private float boardLeft, boardTop, boardSize, cell;
    private float trayTop, trayH, traySlotW, trayLeft;
    private int best;
    private boolean soundOn = true;
    private boolean vibrateOn = true;
    private SharedPreferences prefs;

    private int dragIdx = -1;
    private int selectedIdx = -1;
    private float touchX, touchY, downX, downY;
    private boolean moved;
    private boolean downWasSelected;
    private int hoverBX, hoverBY;
    private boolean hasHover, hoverValid;
    private Set<Integer> hoverClear;

    private String bannerText = "";
    private long bannerUntil;
    private final List<float[]> particles = new ArrayList<>(); // x,y,vx,vy,born,color,size
    private long lastFrameMs;

    private ToneGenerator tone;
    private final RectF gearHit = new RectF();
    private final RectF restartHit = new RectF();
    private boolean newBestFlag;

    private static final int[] PALETTE = {
            0xFFF25C54, 0xFFFF9F2E, 0xFFFFD23E, 0xFF58CC02,
            0xFF2EC4B6, 0xFF3E92FF, 0xFFBF6BFF, 0xFFFF6BD5
    };

    public GameView(Context ctx) { super(ctx); init(ctx); }
    public GameView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(ctx); }

    private void init(Context ctx) {
        setFocusable(true);
        prefs = ctx.getSharedPreferences("blockpop", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        soundOn = prefs.getBoolean("sound", true);
        vibrateOn = prefs.getBoolean("vibrate", true);
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80); } catch (Exception ignored) { tone = null; }
        loadState();
    }

    // ---------- persistence ----------
    private void loadState() {
        String b = prefs.getString("board", "");
        if (b.length() == 64) {
            try {
                for (int i = 0; i < 64; i++) logic.board()[i / 8][i % 8] = b.charAt(i) - '0';
                String[] parts = prefs.getString("tray", "").split(";");
                if (parts.length == 3) {
                    for (int i = 0; i < 3; i++) {
                        String[] f = parts[i].split(":");
                        BlockLogic.Piece pc = new BlockLogic.Piece(Integer.parseInt(f[0]), Integer.parseInt(f[1]));
                        pc.used = "1".equals(f[2]);
                        logic.tray()[i] = pc;
                    }
                    logic.setScore(prefs.getInt("score", 0));
                    logic.setStreak(prefs.getInt("streak", 0));
                    if (logic.allTrayUsed()) logic.refillTray();
                    return;
                }
            } catch (Exception ignored) {}
        }
        logic.newGame();
        save();
    }

    public void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) sb.append(logic.board()[y][x]);
            StringBuilder tb = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                BlockLogic.Piece pc = logic.tray()[i];
                if (i > 0) tb.append(';');
                if (pc != null) tb.append(pc.shapeIdx).append(':').append(pc.color).append(':').append(pc.used ? 1 : 0);
            }
            prefs.edit()
                    .putString("board", sb.toString())
                    .putString("tray", tb.toString())
                    .putInt("score", logic.score())
                    .putInt("streak", logic.streak())
                    .putInt("best", best)
                    .putBoolean("sound", soundOn)
                    .putBoolean("vibrate", vibrateOn)
                    .apply();
        } catch (Exception ignored) {}
    }

    public boolean isSoundOn() { return soundOn; }
    public boolean isVibrateOn() { return vibrateOn; }
    public void setSoundOn(boolean v) { soundOn = v; save(); }
    public void setVibrateOn(boolean v) { vibrateOn = v; save(); }
    public int getBest() { return best; }

    public void restart() {
        logic.newGame();
        selectedIdx = -1; dragIdx = -1; hasHover = false;
        particles.clear(); bannerText = ""; newBestFlag = false;
        save();
        invalidate();
    }

    // ---------- layout ----------
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        W = w; H = h;
        float dp = getResources().getDisplayMetrics().density;
        float header = 118 * dp;
        trayH = 124 * dp;
        float availW = w - 32 * dp;
        float availH = h - header - trayH - 26 * dp;
        boardSize = Math.min(availW, availH);
        boardLeft = (w - boardSize) / 2f;
        boardTop = header;
        cell = boardSize / 8f;
        trayTop = boardTop + boardSize + 18 * dp;
        trayLeft = 16 * dp;
        traySlotW = (w - 32 * dp) / 3f;
        gearHit.set(w - 66 * dp, 14 * dp, w - 12 * dp, 68 * dp);
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    // ---------- drawing helpers ----------
    private int shade(int color, float f) {
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * f));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * f));
        int b = Math.min(255, Math.round((color & 0xFF) * f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void drawBlock(Canvas canvas, float x, float y, float size, int colorIdx, int alpha) {
        int base = PALETTE[Math.max(0, Math.min(PALETTE.length - 1, colorIdx - 1))];
        float pad = Math.max(1.5f, size * 0.045f);
        rect.set(x + pad, y + pad, x + size - pad, y + size - pad);
        float rad = size * 0.20f;
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(alpha);
        paint.setColor(shade(base, 0.72f));
        canvas.drawRoundRect(rect.left, rect.top + size * 0.07f, rect.right, rect.bottom, rad, rad, paint);
        paint.setColor(base);
        canvas.drawRoundRect(rect, rad, rad, paint);
        // top highlight
        paint.setColor(shade(base, 1.28f));
        paint.setAlpha(Math.min(255, (int) (alpha * 0.85f)));
        RectF hi = new RectF(rect.left + size * 0.10f, rect.top + size * 0.08f,
                rect.right - size * 0.10f, rect.top + size * 0.42f);
        canvas.drawRoundRect(hi, rad * 0.7f, rad * 0.7f, paint);
        // inner bevel
        paint.setColor(shade(base, 1.12f));
        paint.setAlpha((int) (alpha * 0.55f));
        RectF inner = new RectF(rect.left + size * 0.20f, rect.top + size * 0.20f,
                rect.right - size * 0.20f, rect.bottom - size * 0.20f);
        canvas.drawRoundRect(inner, rad * 0.6f, rad * 0.6f, paint);
        paint.setAlpha(255);
    }

    private void drawText(Canvas canvas, String text, float x, float y, float sizeSp, int color, boolean center, boolean bold) {
        float scaled = sizeSp * getResources().getDisplayMetrics().scaledDensity;
        textPaint.setTextSize(scaled);
        textPaint.setColor(color);
        textPaint.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        textPaint.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
        canvas.drawText(text, x, y, textPaint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = SystemClock.elapsedRealtime();
        float dt = lastFrameMs == 0 ? 0.016f : Math.min(0.05f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;

        // background gradient
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, H, 0xFF2E7CF6, 0xFF1B3FA0, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, W, H, paint);
        paint.setShader(null);

        // header: crown + best, score, gear
        drawText(canvas, "👑", dp(18), dp(52), 26, 0xFFFFD23E, false, true);
        drawText(canvas, String.valueOf(best), dp(56), dp(52), 20, 0xFFFFD23E, false, true);
        drawText(canvas, String.valueOf(logic.score()), W / 2f, dp(66), 40, 0xFFFFFFFF, true, true);
        drawText(canvas, "⚙", W - dp(39), dp(54), 28, 0xFFFFFFFF, true, false);

        // board background
        rect.set(boardLeft - dp(5), boardTop - dp(5), boardLeft + boardSize + dp(5), boardTop + boardSize + dp(5));
        paint.setColor(0xFF131C47);
        canvas.drawRoundRect(rect, dp(16), dp(16), paint);

        // ghost preview
        if (dragIdx >= 0 && hasHover) {
            BlockLogic.Piece pc = logic.tray()[dragIdx];
            boolean clears = hoverClear != null && !hoverClear.isEmpty();
            paint.setStyle(Paint.Style.FILL);
            for (int[] c : pc.cells()) {
                float gx = boardLeft + (hoverBX + c[0]) * cell;
                float gy = boardTop + (hoverBY + c[1]) * cell;
                rect.set(gx + 2, gy + 2, gx + cell - 2, gy + cell - 2);
                paint.setColor(clears ? 0x66BFF3FF : (hoverValid ? 0x55FFFFFF : 0x44FF5A5A));
                canvas.drawRoundRect(rect, cell * 0.18f, cell * 0.18f, paint);
            }
            if (clears) {
                paint.setColor(0x33BFF3FF);
                for (int code : hoverClear) {
                    float gx = boardLeft + (code % 8) * cell;
                    float gy = boardTop + (code / 8) * cell;
                    rect.set(gx + 1, gy + 1, gx + cell - 1, gy + cell - 1);
                    canvas.drawRoundRect(rect, cell * 0.15f, cell * 0.15f, paint);
                }
            }
        }

        // placed blocks
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int v = logic.board()[y][x];
                float gx = boardLeft + x * cell;
                float gy = boardTop + y * cell;
                if (v == 0) {
                    rect.set(gx + 1.5f, gy + 1.5f, gx + cell - 1.5f, gy + cell - 1.5f);
                    paint.setColor(0xFF1C2757);
                    canvas.drawRoundRect(rect, cell * 0.16f, cell * 0.16f, paint);
                } else {
                    drawBlock(canvas, gx, gy, cell, v, 255);
                }
            }
        }

        // tray slots + pieces
        float trayBottom = trayTop + trayH;
        for (int i = 0; i < 3; i++) {
            float sx = trayLeft + i * traySlotW;
            rect.set(sx + dp(4), trayTop, sx + traySlotW - dp(4), trayBottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x26FFFFFF);
            canvas.drawRoundRect(rect, dp(16), dp(16), paint);
            if (i == selectedIdx) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2.5f));
                paint.setColor(0xFFFFD23E);
                canvas.drawRoundRect(rect, dp(16), dp(16), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            BlockLogic.Piece pc = logic.tray()[i];
            if (pc == null || pc.used) continue;
            if (i == dragIdx && moved) continue; // drawn floating instead
            float bc = Math.min((traySlotW - dp(28)) / pc.width(), (trayH - dp(28)) / pc.height());
            bc = Math.min(bc, cell * 0.72f);
            float pw = pc.width() * bc, ph = pc.height() * bc;
            float ox = sx + (traySlotW - pw) / 2f;
            float oy = trayTop + (trayH - ph) / 2f;
            for (int[] c : pc.cells()) drawBlock(canvas, ox + c[0] * bc, oy + c[1] * bc, bc, pc.color, 255);
        }

        // dragged piece (lifted above finger)
        if (dragIdx >= 0 && moved) {
            BlockLogic.Piece pc = logic.tray()[dragIdx];
            float bc = cell;
            float pw = pc.width() * bc, ph = pc.height() * bc;
            float ox = touchX - pw / 2f;
            float oy = touchY - ph - dp(78);
            paint.setColor(0x33000000);
            paint.setStyle(Paint.Style.FILL);
            for (int[] c : pc.cells()) {
                rect.set(ox + c[0] * bc + dp(3), oy + c[1] * bc + dp(6), ox + (c[0] + 1) * bc - dp(1), oy + (c[1] + 1) * bc + dp(2));
                canvas.drawRoundRect(rect, bc * 0.2f, bc * 0.2f, paint);
            }
            for (int[] c : pc.cells()) drawBlock(canvas, ox + c[0] * bc, oy + c[1] * bc, bc, pc.color, 245);
        }

        // particles
        List<float[]> dead = new ArrayList<>();
        for (float[] pt : particles) {
            long age = now - (long) pt[4];
            if (age > 560) { dead.add(pt); continue; }
            pt[1] += pt[3] * dt;
            pt[0] += pt[2] * dt;
            pt[3] += dp(620) * dt;
            paint.setColor((int) pt[5]);
            paint.setAlpha(Math.max(0, 255 - (int) (255 * age / 560f)));
            canvas.drawCircle(pt[0], pt[1], pt[6], paint);
            paint.setAlpha(255);
        }
        particles.removeAll(dead);
        if (!particles.isEmpty()) postInvalidateDelayed(16);

        // combo banner
        if (!bannerText.isEmpty() && now < bannerUntil) {
            float remain = (bannerUntil - now) / 1100f;
            paint.setAlpha(Math.min(255, (int) (255 * Math.min(1f, remain * 2f))));
            textPaint.setTextSize(dp(46));
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(0xFFFFD23E);
            textPaint.setShadowLayer(dp(6), 0, dp(3), 0xAA000000);
            canvas.drawText(bannerText, W / 2f, boardTop + boardSize / 2f, textPaint);
            textPaint.clearShadowLayer();
            paint.setAlpha(255);
            if (remain > 0) postInvalidateDelayed(50);
        }

        drawText(canvas, "Drag • Drop • Blast!", W / 2f, H - dp(14), 13, 0xB3FFFFFF, true, false);

        // game over overlay
        if (logic.isGameOver()) {
            paint.setColor(0xB3000000);
            canvas.drawRect(0, 0, W, H, paint);
            float pw = Math.min(W - dp(48), dp(320));
            float ph = dp(250);
            float px = (W - pw) / 2f, py = (H - ph) / 2f;
            rect.set(px, py, px + pw, py + ph);
            paint.setColor(0xFF1B2655);
            canvas.drawRoundRect(rect, dp(22), dp(22), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(0xFFFFD23E);
            canvas.drawRoundRect(rect, dp(22), dp(22), paint);
            paint.setStyle(Paint.Style.FILL);
            drawText(canvas, "GAME OVER", W / 2f, py + dp(58), 32, 0xFFFFFFFF, true, true);
            if (newBestFlag) drawText(canvas, "🏆 NEW BEST!", W / 2f, py + dp(92), 18, 0xFFFFD23E, true, true);
            drawText(canvas, "Score  " + logic.score(), W / 2f, py + dp(128), 22, 0xFFFFFFFF, true, true);
            drawText(canvas, "Best  " + best, W / 2f, py + dp(158), 18, 0xBFFFFFFF, true, false);
            float bw = pw - dp(56), bh = dp(52);
            restartHit.set(px + dp(28), py + ph - bh - dp(24), px + dp(28) + bw, py + ph - dp(24));
            paint.setColor(0xFF58CC02);
            canvas.drawRoundRect(restartHit, dp(16), dp(16), paint);
            drawText(canvas, "▶  PLAY AGAIN", W / 2f, restartHit.centerY() + dp(8), 20, 0xFFFFFFFF, true, true);
        }
    }

    // ---------- touch ----------
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (logic.isGameOver()) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && restartHit.contains(x, y)) restart();
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (gearHit.contains(x, y)) {
                    if (onSettingsRequest != null) onSettingsRequest.run();
                    return true;
                }
                touchX = x; touchY = y; downX = x; downY = y; moved = false;
                // tap board with a selected piece -> place centered on tap
                if (selectedIdx >= 0 && x >= boardLeft && x <= boardLeft + boardSize && y >= boardTop && y <= boardTop + boardSize) {
                    BlockLogic.Piece pc = logic.tray()[selectedIdx];
                    int bx = Math.round((x - boardLeft) / cell - pc.width() / 2f);
                    int by = Math.round((y - boardTop) / cell - pc.height() / 2f);
                    placeAt(selectedIdx, bx, by);
                    return true;
                }
                int idx = trayIndexAt(x, y);
                if (idx >= 0) {
                    downWasSelected = (selectedIdx == idx);
                    selectedIdx = idx;
                    dragIdx = idx;
                    updateHover();
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragIdx >= 0) {
                    touchX = x; touchY = y;
                    if (Math.hypot(x - downX, y - downY) > dp(12)) moved = true;
                    updateHover();
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragIdx >= 0) {
                    if (moved) {
                        if (hasHover && hoverValid) placeAt(dragIdx, hoverBX, hoverBY);
                        else playNack();
                    } else {
                        // tap: toggle selection (tap again deselects)
                        if (downWasSelected) selectedIdx = -1;
                        else selectedIdx = dragIdx;
                    }
                    dragIdx = -1; hasHover = false;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragIdx = -1; hasHover = false; moved = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int trayIndexAt(float x, float y) {
        if (y < trayTop || y > trayTop + trayH) return -1;
        int idx = (int) ((x - trayLeft) / traySlotW);
        if (idx < 0 || idx > 2) return -1;
        BlockLogic.Piece pc = logic.tray()[idx];
        if (pc == null || pc.used) return -1;
        return idx;
    }

    private void updateHover() {
        hasHover = false; hoverValid = false; hoverClear = null;
        if (dragIdx < 0) return;
        BlockLogic.Piece pc = logic.tray()[dragIdx];
        float bc = cell;
        float ox = touchX - pc.width() * bc / 2f;
        float oy = touchY - pc.height() * bc - dp(78);
        hoverBX = Math.round((ox - boardLeft) / cell);
        hoverBY = Math.round((oy - boardTop) / cell);
        hasHover = true;
        hoverValid = logic.canPlace(pc.shapeIdx, hoverBX, hoverBY);
        if (hoverValid) hoverClear = logic.wouldClearCells(pc.shapeIdx, hoverBX, hoverBY);
    }

    private boolean placeAt(int idx, int bx, int by) {
        int before = logic.score();
        int pts = logic.place(idx, bx, by);
        if (pts < 0) { playNack(); return false; }
        selectedIdx = -1;
        int lines = logic.lastLinesCleared();
        if (logic.score() > best) {
            best = logic.score();
            if (best > before) newBestFlag = true;
        }
        if (lines > 0) {
            spawnParticles();
            bannerText = lines >= 4 ? "AMAZING!" : lines == 3 ? "EXCELLENT!" : lines == 2 ? "AWESOME!" : (logic.streak() >= 3 ? "COMBO x" + logic.streak() : "GREAT!");
            bannerUntil = SystemClock.elapsedRealtime() + 1100;
            playClear();
            vibrate(55);
        } else {
            playPlace();
            vibrate(18);
        }
        save();
        invalidate();
        return true;
    }

    private void spawnParticles() {
        long now = SystemClock.elapsedRealtime();
        java.util.Random r = new java.util.Random();
        for (int[] cb : logic.lastCleared()) {
            int color = PALETTE[Math.max(0, Math.min(PALETTE.length - 1, cb[2] - 1))];
            float cx = boardLeft + (cb[0] + 0.5f) * cell;
            float cy = boardTop + (cb[1] + 0.5f) * cell;
            for (int i = 0; i < 5; i++) {
                float ang = (float) (r.nextDouble() * Math.PI * 2);
                float sp = cell * (1.2f + r.nextFloat() * 2.2f);
                particles.add(new float[]{cx, cy, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - cell, now, color, cell * (0.06f + r.nextFloat() * 0.08f)});
            }
        }
        postInvalidateDelayed(16);
    }

    private void playPlace() {
        if (soundOn && tone != null) { try { tone.startTone(ToneGenerator.TONE_PROP_BEEP, 70); } catch (Exception ignored) {} }
    }
    private void playClear() {
        if (soundOn && tone != null) { try { tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 160); } catch (Exception ignored) {} }
    }
    private void playNack() {
        if (soundOn && tone != null) { try { tone.startTone(ToneGenerator.TONE_PROP_NACK, 90); } catch (Exception ignored) {} }
    }

    private void vibrate(long ms) {
        if (!vibrateOn) return;
        try {
            Vibrator v = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDetachedFromWindow() {
        try { if (tone != null) tone.release(); } catch (Exception ignored) {}
        tone = null;
        super.onDetachedFromWindow();
    }
}
