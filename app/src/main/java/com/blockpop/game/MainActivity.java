package com.blockpop.game;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.WindowManager;

public final class MainActivity extends Activity {
    private GameView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        gameView = new GameView(this);
        gameView.onSettingsRequest = this::showSettings;
        setContentView(gameView);
    }

    private void showSettings() {
        final GameView gv = gameView;
        if (gv == null) return;
        String soundLabel = gv.isSoundOn() ? "Sound: ON" : "Sound: OFF";
        String vibLabel = gv.isVibrateOn() ? "Vibration: ON" : "Vibration: OFF";
        String[] items = {soundLabel, vibLabel, "Restart game", "How to play"};
        new AlertDialog.Builder(this)
                .setTitle("⚙ Settings")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        gv.setSoundOn(!gv.isSoundOn());
                    } else if (which == 1) {
                        gv.setVibrateOn(!gv.isVibrateOn());
                    } else if (which == 2) {
                        gv.restart();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("How to play")
                                .setMessage("Drag a block tray piece onto the 8×8 board (or tap a piece, then tap the board).\n\nFill a full row or column to blast it and score. Chain clears for COMBO bonuses.\n\nThe game ends when no piece fits anywhere. Good luck — beat your best!")
                                .setPositiveButton("Got it", null)
                                .show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }
}
