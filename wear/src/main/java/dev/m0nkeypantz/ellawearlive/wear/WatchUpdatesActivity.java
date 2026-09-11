package dev.m0nkeypantz.ellawearlive.wear;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Settings and updates are reached by holding the orb or sign-in title. */
public final class WatchUpdatesActivity extends Activity implements WatchUpdateManager.Listener {
    private WatchUpdateManager manager;
    private TextView status, version, assistantStatus;
    private Button assistant;
    private ProgressBar progress;
    private Button action, cancel;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() { @Override public void run() { manager.refresh(); changed(); handler.postDelayed(this, 1000); } };
    private boolean permissionOpened;
    private String localError;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); manager = WatchUpdateManager.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(0xff080c19);
        LinearLayout column = new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL); column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(42), dp(32), dp(42), dp(38)); scroll.addView(column);
        TextView title = text("WatchGPT", 18); title.setTypeface(null, Typeface.BOLD); column.addView(title, params(-1, 28));
        version = text("", 11); column.addView(version, params(-1, 32));
        status = text("Checking", 12); status.setMinHeight(dp(45)); column.addView(status, params(-1, -2));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); progress.setMax(100);
        LinearLayout.LayoutParams bar = params(-1, 5); bar.topMargin = dp(8); bar.bottomMargin = dp(12); column.addView(progress, bar);
        action = button("Check for updates", this::act); column.addView(action, params(-1, 44));
        cancel = button("Cancel download", manager::cancel); LinearLayout.LayoutParams gap = params(-1, 44); gap.topMargin = dp(8); column.addView(cancel, gap);
        Button account = button("ChatGPT account", () -> { setResult(RESULT_OK, new Intent().putExtra("account", true)); finish(); });
        LinearLayout.LayoutParams accountGap = params(-1, 44); accountGap.topMargin = dp(14); column.addView(account, accountGap);
        assistant = button("Set as assistant", () -> { if (!WatchAssistant.choose(this, 8201)) assistantStatus.setText("Open the watch's button or default-app settings to choose WatchGPT."); });
        LinearLayout.LayoutParams assistantGap = params(-1, 44); assistantGap.topMargin = dp(12); column.addView(assistant, assistantGap);
        assistantStatus = text("", 10); assistantStatus.setTextColor(0xffa8b2c4); column.addView(assistantStatus, params(-1, -2));
        Button display = button("Always-on display", () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)); }
            catch (RuntimeException unsupported) { try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (RuntimeException ignored) { assistantStatus.setText("Enable Always On Display in your watch settings."); } }
        });
        LinearLayout.LayoutParams displayGap = params(-1, 44); displayGap.topMargin = dp(10); column.addView(display, displayGap);
        Button back = button("Back to WatchGPT", this::finish); LinearLayout.LayoutParams backGap = params(-1, 44); backGap.topMargin = dp(8); column.addView(back, backGap);
        setContentView(scroll); changed();
    }
    @Override protected void onStart() { super.onStart(); manager.addListener(this); handler.post(poll); manager.check(false); }
    @Override protected void onStop() { handler.removeCallbacks(poll); manager.removeListener(this); super.onStop(); }
    @Override protected void onResume() {
        super.onResume();
        assistant.setText(WatchAssistant.selected(this) ? "Assistant settings" : "Set as assistant");
        assistantStatus.setText(WatchAssistant.description(this));
        if (permissionOpened) { permissionOpened = false; changed(); }
    }
    private void act() {
        localError = null;
        WatchUpdateManager.Snapshot s = manager.snapshot();
        if (s.state() == WatchUpdateManager.State.READY) {
            if (!manager.mayInstall()) {
                try { permissionOpened = true; startActivity(manager.permissionIntent()); }
                catch (Exception unsupported) { permissionOpened = false; localError = "This watch doesn't expose install permission. Enable it through your watch's sideloading setup."; changed(); }
            } else manager.install();
        } else if (s.state() == WatchUpdateManager.State.CONFIRM) {
            android.app.PendingIntent confirmation = manager.confirmationAction();
            if (confirmation != null) try { confirmation.send(); } catch (Exception unsupported) { localError = "This watch couldn't open install confirmation."; changed(); }
        } else if (s.available()) manager.download();
        else manager.check(true);
    }
    @Override public void changed() {
        WatchUpdateManager.Snapshot s = manager.snapshot();
        version.setText("Installed " + manager.installedVersion() + (s.available() ? "  →  " + s.version() : ""));
        status.setText(localError != null ? localError : s.message() + (s.progress() >= 0 && s.state() == WatchUpdateManager.State.DOWNLOADING ? "  " + s.progress() + "%" : ""));
        boolean busy = s.state() == WatchUpdateManager.State.CHECKING || s.state() == WatchUpdateManager.State.DOWNLOADING
            || s.state() == WatchUpdateManager.State.VERIFYING || s.state() == WatchUpdateManager.State.INSTALLING;
        progress.setVisibility(busy ? android.view.View.VISIBLE : android.view.View.GONE);
        progress.setIndeterminate(s.progress() < 0); if (s.progress() >= 0) progress.setProgress(s.progress());
        action.setEnabled(!busy && (s.state() != WatchUpdateManager.State.CONFIRM || manager.confirmationAction() != null)); action.setAlpha(busy ? .5f : 1);
        action.setText(s.state() == WatchUpdateManager.State.READY ? manager.mayInstall() ? "Install update" : "Allow updates"
            : s.state() == WatchUpdateManager.State.CONFIRM ? "Confirm install" : s.available() ? "Download update" : "Check for updates");
        cancel.setVisibility(s.state() == WatchUpdateManager.State.DOWNLOADING || s.state() == WatchUpdateManager.State.VERIFYING
            || s.state() == WatchUpdateManager.State.READY || s.state() == WatchUpdateManager.State.CONFIRM ? android.view.View.VISIBLE : android.view.View.GONE);
        cancel.setText(s.state() == WatchUpdateManager.State.CONFIRM ? "Cancel install" : "Cancel download");
    }
    private TextView text(String value, int size) { TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(Color.WHITE); v.setGravity(Gravity.CENTER); return v; }
    private Button button(String value, Runnable action) {
        Button v = new Button(this); v.setText(value); v.setTextSize(11); v.setAllCaps(false); v.setTextColor(Color.WHITE);
        v.setPadding(dp(4), 0, dp(4), 0); v.setMinHeight(0); v.setMinimumHeight(0);
        GradientDrawable background = new GradientDrawable(); background.setColor(0xff192338); background.setCornerRadius(dp(24)); background.setStroke(dp(1), 0xff35485f); v.setBackground(background);
        v.setOnClickListener(view -> action.run()); return v;
    }
    private LinearLayout.LayoutParams params(int width, int height) { return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height)); }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
