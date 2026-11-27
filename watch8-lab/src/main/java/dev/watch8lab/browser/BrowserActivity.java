package dev.watch8lab.browser;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.util.List;
import org.mozilla.geckoview.*;

public final class BrowserActivity extends Activity {
    private static final String TAG = "Watch8Lab";
    private static final String CHAT = "https://chatgpt.com/";
    private static final String DOTS = "https://chatgpt.com/dots";
    private static final String LOGIN = "https://chatgpt.com/auth/login";
    private static final int REQUEST_MIC = 71;
    private static GeckoRuntime runtime;
    private GeckoView web;
    private GeckoSession session;
    private TextView status;
    private boolean desktop, foreground, micArmed, canGoBack;
    private String destination = CHAT, current = CHAT;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            desktop = state.getBoolean("desktop");
            destination = state.getBoolean("dots") ? DOTS : CHAT;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(24), dp(12), dp(24), 0);
        Button chat = button("Chat"), dots = button("Dots"), menu = button("⋮");
        bar.addView(chat, new LinearLayout.LayoutParams(0, dp(36), 1));
        bar.addView(dots, new LinearLayout.LayoutParams(0, dp(36), 1));
        bar.addView(menu, new LinearLayout.LayoutParams(dp(35), dp(36)));
        root.addView(bar);
        web = new GeckoView(this);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        status = new TextView(this);
        status.setTextColor(0xffc7d7d6);
        status.setTextSize(10);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(25), dp(1), dp(25), dp(12));
        root.addView(status);
        setContentView(root);
        chat.setOnClickListener(v -> navigate(CHAT, false));
        dots.setOnClickListener(v -> navigate(DOTS, true));
        menu.setOnClickListener(this::menu);
        report("Bereit");
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text); b.setTextSize(12); b.setAllCaps(false);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        return b;
    }
    private void report(String event) {
        status.setText((desktop ? "Desktop" : "Mobil") + (micArmed ? " · Mic an" : " · Mic aus") + "\n" + event);
        // Never log arbitrary URLs, conversation text, cookies or credentials.
        Log.i(TAG, event);
    }
    @Override protected void onStart() {
        super.onStart(); foreground = true;
        if (session == null) open();
        if (session != null) { session.setActive(true); session.setFocused(true); }
    }
    @Override protected void onStop() {
        foreground = false;
        if (micArmed) { micArmed = false; close(); }
        else if (session != null) { session.setFocused(false); session.setActive(false); }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onStop();
    }
    @Override protected void onDestroy() { close(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("desktop", desktop); out.putBoolean("dots", DOTS.equals(destination));
    }
    private void open() {
        if (!foreground || session != null) return;
        try {
            if (runtime == null) runtime = GeckoRuntime.create(getApplicationContext(),
                new GeckoRuntimeSettings.Builder().javaScriptEnabled(true)
                    .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                    .remoteDebuggingEnabled(false).consoleOutput(false).build());
            GeckoSession created = new GeckoSession(new GeckoSessionSettings.Builder()
                .allowJavascript(true).usePrivateMode(false)
                .userAgentMode(desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP : GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP : GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .suspendMediaWhenInactive(true).build());
            session = created; current = destination;
            created.setNavigationDelegate(navigation);
            created.setPermissionDelegate(permissions);
            created.setContentDelegate(new GeckoSession.ContentDelegate() {
                @Override public void onCrash(GeckoSession source) { failed(source); }
                @Override public void onKill(GeckoSession source) { failed(source); }
            });
            created.setProgressDelegate(new GeckoSession.ProgressDelegate() {
                @Override public void onPageStart(GeckoSession source, String url) {
                    if (source == session) report("Lade Seite");
                }
                @Override public void onPageStop(GeckoSession source, boolean success) {
                    if (source == session) report(success ? "Seite geladen" : "Ladevorgang beendet");
                }
            });
            created.open(runtime);
            web.setSession(created);
            created.setActive(true); created.setFocused(true);
            created.loadUri(destination);
        } catch (RuntimeException failed) {
            close(); report("Browserstart fehlgeschlagen");
        }
    }
    private void failed(GeckoSession source) {
        if (source != session) return;
        micArmed = false; close();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        report("Browser gestoppt – neu laden");
    }
    private void close() {
        GeckoSession old = session; session = null; canGoBack = false;
        if (old != null) {
            web.releaseSession();
            if (old.isOpen()) { old.setActive(false); old.close(); }
        }
    }
    private void navigate(String uri, boolean desktopMode) {
        if (!foreground || !OriginPolicy.navigation(uri)) return;
        destination = uri;
        boolean reopen = micArmed || desktop != desktopMode;
        desktop = desktopMode;
        if (reopen) {
            micArmed = false;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            close();
        }
        if (session == null) open(); else session.loadUri(uri);
    }
    private void menu(View anchor) {
        PopupMenu p = new PopupMenu(this, anchor);
        p.getMenu().add(0, 1, 0, desktop ? "Mobile Website" : "Desktopwebsite");
        p.getMenu().add(0, 2, 1, micArmed ? "Mikrofon aus" : "Mikrofon erlauben");
        p.getMenu().add(0, 3, 2, "Neu laden");
        p.getMenu().add(0, 4, 3, "Zurück");
        p.getMenu().add(0, 5, 4, "Anmelden");
        p.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: navigate(destination, !desktop); return true;
                case 2: toggleMic(); return true;
                case 3: navigate(destination, desktop); return true;
                case 4: onBackPressed(); return true;
                case 5: navigate(LOGIN, desktop); return true;
                default: return false;
            }
        });
        p.show();
    }
    private void toggleMic() {
        if (micArmed) {
            micArmed = false; close(); open();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            report("Mikrofon aus"); return;
        }
        if (session == null || !OriginPolicy.chatPage(current)) { report("Erst ChatGPT öffnen"); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
        } else armMic();
    }
    private void armMic() {
        if (!foreground || session == null || !OriginPolicy.chatPage(current)) return;
        micArmed = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        report("Voice auf Webseite starten");
    }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code == REQUEST_MIC) {
            if (grants.length == 1 && grants[0] == PackageManager.PERMISSION_GRANTED) armMic();
            else report("Mikrofon verweigert");
        }
    }
    private boolean capture(GeckoSession source, String uri) {
        return source == session && OriginPolicy.capture(uri, current, foreground, micArmed,
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
    }
    private final GeckoSession.NavigationDelegate navigation = new GeckoSession.NavigationDelegate() {
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession source, LoadRequest request) {
            if (source != session || !OriginPolicy.navigation(request.uri)) {
                if (source == session) report("Navigation blockiert");
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            if (request.target == TARGET_WINDOW_NEW) {
                web.post(() -> { if (source == session) navigate(request.uri, desktop); });
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
        @Override public void onLocationChange(GeckoSession source, String url,
                List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean gesture) {
            if (source != session) return;
            current = url == null ? "" : url;
            if (micArmed && !OriginPolicy.chatPage(current)) {
                micArmed = false;
                close();
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                // Reopen only an allowlisted address after releasing any capture.
                if (OriginPolicy.navigation(current)) { destination = current; web.post(() -> open()); }
            }
            report(OriginPolicy.navigation(current) ? OriginPolicy.host(current) : "Unbekannte Adresse");
        }
        @Override public void onCanGoBack(GeckoSession source, boolean value) {
            if (source == session) canGoBack = value;
        }
        @Override public GeckoResult<String> onLoadError(GeckoSession source, String uri, WebRequestError error) {
            if (source == session) report("Ladefehler – WLAN prüfen");
            return null;
        }
    };
    private final GeckoSession.PermissionDelegate permissions = new GeckoSession.PermissionDelegate() {
        @Override public void onAndroidPermissionsRequest(GeckoSession source, String[] wanted, Callback callback) {
            if (!capture(source, current) || wanted == null || wanted.length == 0) { callback.reject(); return; }
            for (String p : wanted) if (!Manifest.permission.RECORD_AUDIO.equals(p)) { callback.reject(); return; }
            callback.grant();
        }
        @Override public void onMediaPermissionRequest(GeckoSession source, String uri, MediaSource[] video,
                MediaSource[] audio, MediaCallback callback) {
            if (!capture(source, uri) || (video != null && video.length > 0) || audio == null) {
                callback.reject(); report("Media abgelehnt"); return;
            }
            for (MediaSource m : audio) {
                if (m.type == MediaSource.TYPE_AUDIO && m.source == MediaSource.SOURCE_MICROPHONE) {
                    callback.grant((MediaSource) null, m); report("Mikrofon an Webseite freigegeben"); return;
                }
            }
            callback.reject(); report("Kein Mikrofon gefunden");
        }
        @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession source, ContentPermission p) {
            boolean allow = capture(source, p.uri) &&
                (p.permission == PERMISSION_AUTOPLAY_AUDIBLE || p.permission == PERMISSION_AUTOPLAY_INAUDIBLE);
            return GeckoResult.fromValue(allow ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
        }
    };
    @Override public void onBackPressed() {
        if (session != null && canGoBack && !micArmed) session.goBack();
        else finish();
    }
}
