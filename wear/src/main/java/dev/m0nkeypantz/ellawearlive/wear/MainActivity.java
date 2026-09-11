package dev.m0nkeypantz.ellawearlive.wear;

import android.Manifest;
import androidx.activity.ComponentActivity;
import androidx.wear.ambient.AmbientLifecycleObserver;
import androidx.wear.ambient.AmbientLifecycleObserverKt;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.List;
import org.json.JSONObject;
import org.mozilla.geckoview.*;

/** Sign-in owns the first run; a verified browser session automatically hands the screen to Ella. */
public final class MainActivity extends ComponentActivity {
    private static final int BACKGROUND = Color.BLACK, MIC_REQUEST = 41;
    private static final String HOME = "https://chatgpt.com/", LOGIN = "https://chatgpt.com/auth/login";
    private static final String EXTENSION = "ella-watch-voice@local", ACCOUNT_HINT = "account_previously_verified";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final VoicePresentation presentation = new VoicePresentation();
    private GeckoView browser;
    private GeckoSession session;
    private WebExtension.Port port;
    private WatchFlow flow;
    private WatchFlow.Screen shownScreen;
    private LinearLayout overlay, browserChrome, gate;
    private VoiceOrbView orb;
    private TextView phase, clockText, host, browserTitle, gateTitle, gateDetail;
    private ProgressBar pageProgress, gateProgress;
    private Button browserBack, browserAction, retry, signIn;
    private boolean foreground, requested, muted, startDispatched, extensionReady, canGoBack, loginNavigationPending;
    private String location = HOME;
    private int generation;
    private volatile String lastState = "LOADING";
    private volatile boolean rtcConnected, observerReady, documentVisible;
    private volatile long sentPackets, receivedPackets;
    private boolean microphoneActive;
    private String peerState = "UNAVAILABLE", observerStatus = "INITIALIZING", webActivity = "NONE";
    private long snapshotAt = -1;
    private String shownTitle = "";
    private boolean presentationTickPending;
    private WatchUpdateManager updates;
    private boolean accountRequested;
    private boolean ambient, ambientLowBit, burnInProtection, browserSleeping, clockReceiverRegistered, assistantLaunchPending;
    private AmbientLifecycleObserver ambientObserver;
    private final WatchUpdateManager.Listener updateListener = () -> { if (foreground && !requested) renderVoice(); };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        flow = new WatchFlow(hadAccount());
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(BACKGROUND);
        browser = new GeckoView(this); browser.setBackgroundColor(BACKGROUND);
        root.addView(browser, new FrameLayout.LayoutParams(-1, -1));

        overlay = column(); overlay.setPadding(dp(12), dp(6), dp(12), dp(12)); overlay.setClickable(true);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        clockText = label("", 11, 0xffb7bdc8);
        clockText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        overlay.addView(clockText, new LinearLayout.LayoutParams(-1, dp(16)));
        orb = new VoiceOrbView(this); orb.setContentDescription("Start voice on this watch");
        overlay.addView(orb, new LinearLayout.LayoutParams(-1, 0, 1));
        phase = label("Getting ready", 12, 0xffb8c4d5); phase.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        overlay.addView(phase, new LinearLayout.LayoutParams(-1, dp(20)));
        orb.setOnClickListener(v -> { if (ambient) return; assistantLaunchPending = false; v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); if (requested) endVoice(); else beginVoice(); });
        orb.setOnLongClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); showUpdates(); return true; });

        browserTitle = label("Sign in to ChatGPT", 11, Color.WHITE);
        browserTitle.setOnLongClickListener(v -> { showUpdates(); return true; });
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(-1, dp(26), Gravity.TOP);
        titleParams.setMargins(dp(45), dp(14), dp(45), 0); root.addView(browserTitle, titleParams);
        pageProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pageProgress.setIndeterminate(true);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(-1, dp(2), Gravity.TOP);
        progressParams.setMargins(dp(55), dp(39), dp(55), 0); root.addView(pageProgress, progressParams);
        browserChrome = column();
        host = label("chatgpt.com", 9, 0xffa0b4d1); browserChrome.addView(host, new LinearLayout.LayoutParams(-1, dp(18)));
        LinearLayout browserActions = row();
        browserBack = button("Back", () -> { if (session != null && canGoBack) session.goBack(); });
        browserAction = button("Reload", this::browserAction);
        browserActions.addView(browserBack, new LinearLayout.LayoutParams(dp(76), dp(36)));
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(dp(86), dp(36)); nextParams.leftMargin = dp(6);
        browserActions.addView(browserAction, nextParams);
        browserChrome.addView(browserActions, new LinearLayout.LayoutParams(-1, dp(36)));
        FrameLayout.LayoutParams chromeParams = new FrameLayout.LayoutParams(-1, dp(69), Gravity.BOTTOM);
        root.addView(browserChrome, chromeParams);

        gate = column(); gate.setGravity(Gravity.CENTER); gate.setPadding(dp(44), dp(36), dp(44), dp(36)); gate.setClickable(true);
        gate.addView(label("E L L A", 12, 0xff98ddd9), new LinearLayout.LayoutParams(-1, dp(26)));
        gateProgress = new ProgressBar(this); LinearLayout.LayoutParams spinner = new LinearLayout.LayoutParams(dp(28), dp(28));
        spinner.topMargin = dp(10); spinner.bottomMargin = dp(16); gate.addView(gateProgress, spinner);
        gateTitle = label("Welcome back", 18, Color.WHITE); gateTitle.setTypeface(null, Typeface.BOLD);
        gate.addView(gateTitle, new LinearLayout.LayoutParams(-1, dp(32)));
        gateDetail = label("Checking your ChatGPT session", 11, 0xffa0b0c9); gateDetail.setMaxLines(3);
        gate.addView(gateDetail, new LinearLayout.LayoutParams(-1, dp(48)));
        retry = button("Try again", this::retry);
        LinearLayout.LayoutParams retryParams = actionParams(125); retryParams.topMargin = dp(9); gate.addView(retry, retryParams);
        signIn = button("Sign in", this::restartSignIn);
        LinearLayout.LayoutParams signInParams = actionParams(125); signInParams.topMargin = dp(7); gate.addView(signIn, signInParams);
        root.addView(gate, new FrameLayout.LayoutParams(-1, -1));
        updates = WatchUpdateManager.get(this); WatchUpdateJob.schedule(this);
        setContentView(root); updateClock(); renderVoice(); applyScreen(false);
        ambientObserver = AmbientLifecycleObserverKt.AmbientLifecycleObserver(this, getMainExecutor(), new AmbientLifecycleObserver.AmbientLifecycleCallback() {
            @Override public void onEnterAmbient(AmbientLifecycleObserver.AmbientDetails details) {
                setAmbientMode(true, details.getDeviceHasLowBitAmbient(), details.getBurnInProtectionRequired());
            }
            @Override public void onUpdateAmbient() { updateClock(); shiftAmbientContent(); }
            @Override public void onExitAmbient() { setAmbientMode(false, false, false); }
        });
        getLifecycle().addObserver(ambientObserver);
        handleAssistantIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleAssistantIntent(intent); }
    private void handleAssistantIntent(Intent intent) {
        if (intent != null && Intent.ACTION_ASSIST.equals(intent.getAction())) {
            setTurnScreenOn(true);
            if (!requested) assistantLaunchPending = true;
            maybeBeginAssistant();
        }
    }
    private void maybeBeginAssistant() {
        if (!assistantLaunchPending || !foreground || ambient || requested || !flow.signedIn(System.currentTimeMillis()) || flow.auth() != WatchFlow.Auth.SIGNED_IN || flow.screen() != WatchFlow.Screen.ORB) return;
        assistantLaunchPending = false; beginVoice();
    }

    private final Runnable clockTick = () -> { updateClock(); scheduleClock(); };
    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateClock(); if (!ambient) scheduleClock(); }
    };
    private void updateClock() {
        if (clockText != null) clockText.setText(android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date()));
    }
    private void scheduleClock() {
        clockHandler.removeCallbacks(clockTick);
        if (foreground && !ambient) clockHandler.postDelayed(clockTick, 60000 - System.currentTimeMillis() % 60000 + 25);
    }
    private void shiftAmbientContent() {
        int step = (int) ((System.currentTimeMillis() / 60000) % 8);
        int[] x = { -1, 0, 1, 1, 1, 0, -1, -1 }, y = { -1, -1, -1, 0, 1, 1, 1, 0 };
        overlay.setTranslationX(ambient && burnInProtection ? dp(2) * x[step] : 0);
        overlay.setTranslationY(ambient && burnInProtection ? dp(2) * y[step] : 0);
    }
    void setAmbientMode(boolean enabled, boolean lowBit, boolean burnIn) {
        ambient = enabled; ambientLowBit = lowBit; burnInProtection = burnIn;
        orb.setAmbient(enabled, lowBit); clockHandler.removeCallbacks(clockTick);
        clockText.getPaint().setAntiAlias(!enabled || !lowBit);
        phase.getPaint().setAntiAlias(!enabled || !lowBit);
        clockText.setTextColor(enabled ? 0xff999999 : 0xffb7bdc8);
        phase.setTextColor(enabled ? 0xff777777 : 0xffb8c4d5);
        sendPowerState();
        if (session != null) {
            if (!enabled && browserSleeping) { lastState = "LOADING"; documentVisible = false; snapshotAt = -1; }
            browserSleeping = enabled && !requested;
            session.setActive(!browserSleeping); session.setFocused(!enabled && foreground);
            if (!enabled) send("checkAccount");
        } else if (!enabled && foreground) openBrowser(hadAccount() ? HOME : LOGIN);
        if (enabled) {
            handler.removeCallbacks(presentationTick); presentationTickPending = false;
            phase.animate().cancel(); phase.setAlpha(1); phase.setTranslationY(0);
        }
        updateClock(); shiftAmbientContent(); applyScreen(false); renderVoice(); scheduleClock();
        if (!enabled) maybeBeginAssistant();
    }
    private void sendPowerState() {
        if (port == null || !foreground) return;
        try { port.postMessage(new JSONObject().put("action", "power").put("ambient", ambient)); }
        catch (RuntimeException | org.json.JSONException ignored) { /* The normal port reconnect path handles this. */ }
    }
    private void renderAmbient() {
        overlay.setVisibility(View.VISIBLE); browserChrome.setVisibility(View.GONE); browserTitle.setVisibility(View.GONE);
        pageProgress.setVisibility(View.GONE); gate.setVisibility(View.GONE);
        orb.animate().cancel(); orb.setAlpha(1); orb.setScaleX(1); orb.setScaleY(1); orb.setEnabled(false); orb.setClickable(false);
        shownTitle = requested ? "Voice on" : flow.signedIn(System.currentTimeMillis()) ? "Tap to wake" : "Wake to sign in";
        if (!android.text.TextUtils.equals(phase.getText(), shownTitle)) phase.setText(shownTitle);
        phase.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
    }

    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); view.setGravity(Gravity.CENTER_HORIZONTAL); view.setBackgroundColor(BACKGROUND); return view; }
    private LinearLayout row() { LinearLayout view = new LinearLayout(this); view.setGravity(Gravity.CENTER); return view; }
    private TextView label(String text, float size, int color) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(size); view.setTextColor(color);
        view.setGravity(Gravity.CENTER); view.setIncludeFontPadding(false); return view;
    }
    private LinearLayout.LayoutParams actionParams(int width) { return new LinearLayout.LayoutParams(dp(width), dp(44)); }
    private Button button(String text, Runnable action) {
        Button view = new Button(this); view.setText(text); view.setTextSize(11); view.setTextColor(Color.WHITE);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setAllCaps(false); view.setMinWidth(0); view.setMinimumWidth(0); view.setMinHeight(0); view.setMinimumHeight(0);
        view.setPadding(dp(4), 0, dp(4), 0);
        GradientDrawable shape = new GradientDrawable(); shape.setColor(0xff192338); shape.setCornerRadius(dp(24));
        shape.setStroke(dp(1), 0xff35485f);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x407bddcf), shape, null));
        view.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); action.run(); }); return view;
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private boolean hadAccount() { return getPreferences(MODE_PRIVATE).getBoolean(ACCOUNT_HINT, false); }
    private void rememberAccount(boolean value) { getPreferences(MODE_PRIVATE).edit().putBoolean(ACCOUNT_HINT, value).apply(); }
    private boolean isBrowserScreen() { return flow.screen() == WatchFlow.Screen.SIGN_IN || flow.screen() == WatchFlow.Screen.BROWSER; }

    @Override protected void onStart() {
        super.onStart(); foreground = true;
        updateClock(); scheduleClock();
        if (!clockReceiverRegistered) {
            IntentFilter filter = new IntentFilter(); filter.addAction(Intent.ACTION_TIME_CHANGED); filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(clockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(clockReceiver, filter);
            clockReceiverRegistered = true;
        }
        updates.addListener(updateListener); updates.check(false); updates.refresh();
        if (session == null) {
            flow.checking(hadAccount()); applyScreen(false);
            openBrowser(hadAccount() ? HOME : LOGIN);
        } else {
            // A retained page's pre-sleep READY is not permission to click before it resumes.
            lastState = "LOADING"; documentVisible = false; snapshotAt = -1;
            browserSleeping = ambient && !requested; session.setActive(!browserSleeping); session.setFocused(!ambient);
            sendPowerState(); send("checkAccount"); applyScreen(false);
        }
        maybeBeginAssistant();
    }
    @Override protected void onStop() {
        boolean wasVoice = requested;
        foreground = false; requested = false; assistantLaunchPending = false;
        clockHandler.removeCallbacksAndMessages(null);
        if (clockReceiverRegistered) { unregisterReceiver(clockReceiver); clockReceiverRegistered = false; }
        updates.removeListener(updateListener);
        stopPresentation();
        // Warm idle/sign-in sessions are inactive. Explicitly leaving a voice conversation still closes capture.
        if (session != null && !wasVoice && (flow.screen() == WatchFlow.Screen.SIGN_IN || flow.screen() == WatchFlow.Screen.ORB)) {
            lastState = "LOADING"; documentVisible = false; snapshotAt = -1;
            browserSleeping = true; session.setActive(false); session.setFocused(false);
        } else closeBrowser();
        WatchVoiceService.stop(this);
        ambient = ambientLowBit = burnInProtection = false; orb.setAmbient(false, false); shiftAmbientContent();
        updateWindowFlags(); super.onStop();
    }
    @Override protected void onDestroy() { clockHandler.removeCallbacksAndMessages(null); closeBrowser(); super.onDestroy(); }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (!requested && (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE)) closeBrowser();
    }

    private void openBrowser(String destination) {
        if (!foreground || session != null) return;
        final int attempt = ++generation;
        location = destination; loginNavigationPending = LOGIN.equals(destination);
        GeckoRuntime runtime;
        try { runtime = WatchBrowser.get(this); }
        catch (RuntimeException unavailable) { showFailure("The browser could not start."); return; }
        runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/watchvoice/", EXTENSION)
            .accept(extension -> runOnUiThread(() -> {
                if (!foreground || attempt != generation) return;
                extensionReady = true;
                GeckoSession created = new GeckoSession(new GeckoSessionSettings.Builder().allowJavascript(true).build());
                session = created;
                created.setContentDelegate(new GeckoSession.ContentDelegate() {
                    @Override public void onCrash(GeckoSession source) { browserExited(source); }
                    @Override public void onKill(GeckoSession source) { browserExited(source); }
                });
                created.setNavigationDelegate(navigation); created.setPermissionDelegate(permissions); created.setMediaDelegate(media);
                created.setProgressDelegate(new GeckoSession.ProgressDelegate() {
                    @Override public void onPageStart(GeckoSession source, String url) {
                        if (source == session) { pageProgress.setVisibility(isBrowserScreen() ? View.VISIBLE : View.GONE); }
                    }
                    @Override public void onPageStop(GeckoSession source, boolean success) {
                        if (source != session) return;
                        pageProgress.setVisibility(View.GONE);
                        // A normal redirect can cancel its previous page. onLoadError handles real failures.
                    }
                });
                created.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
                    @Override public void onConnect(WebExtension.Port connectedPort) {
                        if (created != session || !validSender(connectedPort)) { connectedPort.disconnect(); return; }
                        port = connectedPort; connectedPort.setDelegate(portDelegate); sendPowerState(); send("inspect");
                    }
                }, "ellaWatchVoice");
                created.open(runtime); browser.setSession(created); browserSleeping = ambient && !requested; created.setActive(!browserSleeping); created.setFocused(!ambient);
                created.loadUri(destination);
                handler.postDelayed(() -> {
                    if (attempt == generation && foreground && flow.screen() == WatchFlow.Screen.CHECKING)
                        showFailure("We couldn't check your account. Try again when you're connected.");
                }, 16000);
            }), failure -> runOnUiThread(() -> { if (attempt == generation) showFailure("Voice controls could not load. Please try again."); }));
    }
    private boolean validSender(WebExtension.Port candidate) {
        return candidate.sender.session == session && candidate.sender.isTopLevel() && WatchWebPolicy.isChatGpt(candidate.sender.url);
    }
    private final WebExtension.PortDelegate portDelegate = new WebExtension.PortDelegate() {
        @Override public void onPortMessage(Object message, WebExtension.Port source) {
            if (source != port || !validSender(source) || !(message instanceof JSONObject)) return;
            JSONObject value = (JSONObject) message;
            if ("audio".equals(value.optString("kind"))) acceptAudioLevels(value); else acceptSnapshot(value);
        }
        @Override public void onDisconnect(WebExtension.Port source) {
            if (source == port) {
                port = null; rtcConnected = false;
                presentation.updateSession(requested, false, muted, "NONE", SystemClock.elapsedRealtime()); renderVoice();
            }
        }
    };

    /** Called only after the native port's session and origin are validated. */
    void acceptSnapshot(JSONObject value) {
        if (!foreground || (ambient && !requested && !value.optBoolean("visible"))) return;
        String state = value.optString("state", "SETUP");
        if (!java.util.Set.of("READY", "VOICE_OPEN", "MUTED", "SIGN_IN", "VERIFICATION", "SETUP").contains(state)) return;
        WatchFlow.Auth auth;
        try { auth = WatchFlow.Auth.valueOf(value.optString("authState", "UNAVAILABLE")); }
        catch (IllegalArgumentException invalid) { return; }
        long now = System.currentTimeMillis();
        boolean previouslyVerified = flow.signedIn(now);
        lastState = state; muted = "MUTED".equals(state);
        rtcConnected = value.optBoolean("connected") && value.optBoolean("observerReady");
        observerReady = value.optBoolean("observerReady"); documentVisible = value.optBoolean("visible");
        peerState = value.optString("peerState", observerReady ? rtcConnected ? "CONNECTED" : "DISCONNECTED" : "UNAVAILABLE");
        if (!java.util.Set.of("UNAVAILABLE", "NEW", "CONNECTING", "CONNECTED", "DISCONNECTED", "FAILED", "CLOSED").contains(peerState)) peerState = "UNAVAILABLE";
        observerStatus = value.optString("observerStatus", observerReady ? "READY" : "UNAVAILABLE");
        if (!java.util.Set.of("INITIALIZING", "READY", "STALE", "UNAVAILABLE").contains(observerStatus)) observerStatus = "UNAVAILABLE";
        webActivity = value.optString("webActivity", "NONE");
        if (!java.util.Set.of("NONE", "THINKING", "SEARCHING").contains(webActivity)) webActivity = "NONE";
        snapshotAt = SystemClock.elapsedRealtime();
        sentPackets = Math.max(0, value.optLong("sent")); receivedPackets = Math.max(0, value.optLong("received"));
        flow.account(auth, value.optLong("authExpiresAt"), now);
        if (auth == WatchFlow.Auth.UNAVAILABLE && flow.screen() == WatchFlow.Screen.ERROR)
            gateDetail.setText("We couldn't confirm your account. Check your connection and try again.");
        if (auth == WatchFlow.Auth.SIGNED_IN && flow.signedIn(now)) {
            if (accountRequested) { flow.openBrowser(now); accountRequested = false; }
            rememberAccount(true);
            scheduleExpiry(flow.expiresAt());
            if (!previouslyVerified && WatchWebPolicy.isAuthenticationPage(location) && session != null) {
                loginNavigationPending = false; lastState = "LOADING"; session.loadUri(HOME);
            }
        } else if (auth == WatchFlow.Auth.SIGNED_OUT) {
            rememberAccount(false);
            if (requested) { requested = false; closeBrowser(); openBrowser(LOGIN); }
            else ensureSignInPage();
        } else if (auth == WatchFlow.Auth.VERIFICATION) {
            if (requested) { requested = false; closeBrowser(); openBrowser(LOGIN); }
        }
        if (("VOICE_OPEN".equals(lastState) || "MUTED".equals(lastState)) && !requested) {
            // An orphaned website voice panel cannot keep audio running.
            closeBrowser(); openBrowser(flow.signedIn(now) ? HOME : LOGIN); lastState = "LOADING";
        }
        updatePresentation();
        maybeBeginAssistant();
        maybeStartVoice();
        applyScreen(true); renderVoice();
    }

    /** Called only after the same session/origin check used for all native-port messages. */
    void acceptAudioLevels(JSONObject value) {
        if (ambient || !foreground || !requested || !rtcConnected || !observerReady || !documentVisible ||
            !flow.signedIn(System.currentTimeMillis()) || flow.screen() != WatchFlow.Screen.ORB) return;
        presentation.audio(value.optDouble("inputLevel", Double.NaN), value.optDouble("outputLevel", Double.NaN),
            value.optLong("meterAgeMs", Long.MAX_VALUE), SystemClock.elapsedRealtime());
        renderVoice();
    }

    private void updatePresentation() {
        long now = SystemClock.elapsedRealtime();
        boolean panel = "VOICE_OPEN".equals(lastState) || "MUTED".equals(lastState);
        boolean recent = snapshotAt >= 0 && now >= snapshotAt && now - snapshotAt <= 2500;
        presentation.updateSession(foreground && requested && flow.signedIn(System.currentTimeMillis()) && flow.screen() == WatchFlow.Screen.ORB,
            recent && VoiceConnection.live(documentVisible, rtcConnected && observerReady, peerState, observerStatus, panel, microphoneActive),
            muted, webActivity, now);
        if (!rtcConnected) presentation.clearAudio();
    }

    private final GeckoSession.MediaDelegate media = new GeckoSession.MediaDelegate() {
        @Override public void onRecordingStatusChanged(GeckoSession source, RecordingDevice[] devices) {
            if (source != session) return;
            microphoneActive = false;
            for (RecordingDevice device : devices) {
                if (device.type == RecordingDevice.Type.MICROPHONE && device.status == RecordingDevice.Status.RECORDING) microphoneActive = true;
            }
            updatePresentation(); renderVoice();
        }
    };

    /** Bounded troubleshooting output: never emits page text, URLs, account data, or credentials. */
    @Override public void dump(String prefix, java.io.FileDescriptor fd, java.io.PrintWriter writer, String[] args) {
        writer.println(prefix + "EllaVoice version=" + BuildConfig.VERSION_NAME + " screen=" + flow.screen() + " auth=" + flow.auth());
        writer.println(prefix + "EllaVoice requested=" + requested + " foreground=" + foreground + " state=" + lastState + " visible=" + documentVisible + " startDispatched=" + startDispatched);
        writer.println(prefix + "EllaVoice observer=" + observerStatus + " peer=" + peerState + " rtc=" + rtcConnected + " microphone=" + microphoneActive);
        writer.println(prefix + "EllaVoice activity=" + webActivity + " phase=" + presentation.phase(SystemClock.elapsedRealtime()) + " outputMeter=" + presentation.outputAvailable(SystemClock.elapsedRealtime()));
        writer.println(prefix + "EllaVoice ambient=" + ambient + " browserSleeping=" + browserSleeping + " orbFrames=" + orb.diagnosticFrameCount() + " assistantPending=" + assistantLaunchPending);
        writer.println(prefix + "EllaVoice assistantAvailable=" + WatchAssistant.available(this) + " assistantSelected=" + WatchAssistant.selected(this) + " voiceService=" + WatchVoiceService.diagnosticRunning());
    }

    private final Runnable presentationTick = () -> {
        presentationTickPending = false;
        if (foreground && requested && flow.screen() == WatchFlow.Screen.ORB) renderVoice();
    };
    private void stopPresentation() {
        handler.removeCallbacks(presentationTick); presentationTickPending = false; presentation.reset();
        if (orb != null) orb.clearAudio();
        if (phase != null) { phase.animate().cancel(); phase.setAlpha(1); phase.setTranslationY(0); }
    }

    private final Runnable expiry = () -> {
        if (!foreground || !flow.expire(System.currentTimeMillis())) return;
        rememberAccount(false); requested = false; closeBrowser(); applyScreen(true); openBrowser(LOGIN);
    };
    private void scheduleExpiry(long until) {
        handler.removeCallbacks(expiry);
        handler.postDelayed(expiry, Math.max(1, until - System.currentTimeMillis()));
    }
    private void ensureSignInPage() {
        if (session == null || loginNavigationPending || WatchWebPolicy.isAuthenticationPage(location)) return;
        loginNavigationPending = true; session.loadUri(LOGIN);
    }
    private final GeckoSession.NavigationDelegate navigation = new GeckoSession.NavigationDelegate() {
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession source, LoadRequest request) {
            if (source != session || !WatchWebPolicy.mayNavigate(request.uri)) {
                if (source == session) showFailure("That sign-in method needs an unsupported address. Try another option.");
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            if (request.target == TARGET_WINDOW_NEW) {
                handler.post(() -> { if (source == session) source.loadUri(request.uri); });
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
        @Override public void onLocationChange(GeckoSession source, String url,
                List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean gesture) {
            if (source != session) return;
            location = url == null ? "" : url; host.setText(WatchWebPolicy.displayHost(location));
            if (WatchWebPolicy.isAuthenticationPage(location)) {
                requested = false; startDispatched = false; WatchVoiceService.stop(MainActivity.this); stopPresentation();
                flow.authNavigation(); applyScreen(false);
            }
        }
        @Override public void onCanGoBack(GeckoSession source, boolean value) {
            if (source == session) { canGoBack = value; browserBack.setEnabled(value); browserBack.setAlpha(value ? 1 : .45f); }
        }
        @Override public GeckoResult<String> onLoadError(GeckoSession source, String uri, WebRequestError error) {
            if (source == session) showFailure("The sign-in page is unavailable. Check your connection and try again.");
            return null;
        }
    };

    private boolean captureAllowed(String uri) {
        return flow.signedIn(System.currentTimeMillis()) && flow.screen() == WatchFlow.Screen.ORB &&
            WatchWebPolicy.mayCapture(uri, foreground, requested,
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
    }
    private final GeckoSession.PermissionDelegate permissions = new GeckoSession.PermissionDelegate() {
        @Override public void onAndroidPermissionsRequest(GeckoSession source, String[] wanted, Callback callback) {
            if (source != session || !captureAllowed(location) || wanted == null || wanted.length == 0) { callback.reject(); return; }
            for (String permission : wanted) if (!Manifest.permission.RECORD_AUDIO.equals(permission)) { callback.reject(); return; }
            callback.grant();
        }
        @Override public void onMediaPermissionRequest(GeckoSession source, String uri, MediaSource[] video, MediaSource[] audio, MediaCallback callback) {
            if (source != session || !captureAllowed(uri) || (video != null && video.length != 0) || audio == null) { callback.reject(); return; }
            for (MediaSource mic : audio) if (mic.type == MediaSource.TYPE_AUDIO && mic.source == MediaSource.SOURCE_MICROPHONE) {
                callback.grant((MediaSource) null, mic); return;
            }
            callback.reject();
        }
        @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession source, ContentPermission permission) {
            boolean allow = source == session && captureAllowed(permission.uri) &&
                (permission.permission == PERMISSION_AUTOPLAY_AUDIBLE || permission.permission == PERMISSION_AUTOPLAY_INAUDIBLE);
            return GeckoResult.fromValue(allow ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
        }
    };

    private void beginVoice() {
        if (!foreground || ambient || requested) return;
        if (!flow.signedIn(System.currentTimeMillis())) { restartSignIn(); return; }
        if (flow.auth() != WatchFlow.Auth.SIGNED_IN) { send("checkAccount"); renderVoice(); return; }
        java.util.ArrayList<String> needed = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.RECORD_AUDIO);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !getPreferences(MODE_PRIVATE).getBoolean("voice_notification_requested", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("voice_notification_requested", true).apply(); needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) { requestPermissions(needed.toArray(new String[0]), MIC_REQUEST); return; }
        requested = true; startDispatched = false;
        if (session == null) openBrowser(HOME);
        WatchVoiceService.start(this);
        presentation.updateSession(true, false, false, "NONE", SystemClock.elapsedRealtime());
        updateWindowFlags(); renderVoice(); maybeStartVoice();
        int attempt = generation;
        handler.postDelayed(() -> {
            if (attempt == generation && requested && !rtcConnected && !"VOICE_OPEN".equals(lastState) && !"MUTED".equals(lastState)) {
                requested = false; closeBrowser(); lastState = "LOADING"; openBrowser(HOME); updateWindowFlags();
                setVoiceText("Hold for setup");
                orb.setMode(VoiceOrbView.Mode.ERROR);
            }
        }, 20000);
    }
    private void maybeStartVoice() {
        if (startDispatched || !foreground || !requested || !flow.signedIn(System.currentTimeMillis()) ||
            flow.auth() != WatchFlow.Auth.SIGNED_IN || flow.screen() != WatchFlow.Screen.ORB ||
            port == null || !documentVisible || !"READY".equals(lastState) ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        startDispatched = true; send("start");
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == MIC_REQUEST && foreground && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginVoice();
        else if (requestCode == MIC_REQUEST) { setVoiceText("Microphone needed"); }
    }
    private void send(String action) {
        if (port == null || !foreground || !java.util.Set.of("inspect", "checkAccount", "start", "mute", "unmute", "end").contains(action)) return;
        try { port.postMessage(new JSONObject().put("action", action)); }
        catch (RuntimeException | org.json.JSONException disconnected) {
            if (requested) { requested = false; closeBrowser(); }
            showFailure("The voice page disconnected. Please try again.");
        }
    }
    private void renderVoice() {
        if (ambient) { renderAmbient(); return; }
        boolean ready = flow.signedIn(System.currentTimeMillis()) && flow.auth() == WatchFlow.Auth.SIGNED_IN && "READY".equals(lastState) && port != null;
        orb.setEnabled(flow.screen() == WatchFlow.Screen.ORB); orb.setClickable(flow.screen() == WatchFlow.Screen.ORB);
        long now = SystemClock.elapsedRealtime();
        if (requested) {
            VoicePresentation.Phase current = presentation.phase(now);
            switch (current) {
                case SPEAKING -> { setVoiceText("Speaking"); orb.setMode(VoiceOrbView.Mode.SPEAKING); }
                case THINKING -> { setVoiceText("Thinking"); orb.setMode(VoiceOrbView.Mode.THINKING); }
                case SEARCHING -> { setVoiceText("Searching"); orb.setMode(VoiceOrbView.Mode.SEARCHING); }
                case LISTENING -> { setVoiceText("Listening"); orb.setMode(VoiceOrbView.Mode.LISTENING); }
                case MUTED -> { setVoiceText("Mic muted"); orb.setMode(VoiceOrbView.Mode.MUTED); }
                case RECONNECTING -> { setVoiceText("Reconnecting"); orb.setMode(VoiceOrbView.Mode.CONNECTING); }
                default -> { setVoiceText("Connecting"); orb.setMode(VoiceOrbView.Mode.CONNECTING); }
            }
            orb.setAudioLevels(presentation.input(now), presentation.output(now));
            if (foreground && flow.screen() == WatchFlow.Screen.ORB && !presentationTickPending) {
                presentationTickPending = true; handler.postDelayed(presentationTick, 160);
            }
        } else if (ready) {
            setVoiceText(updates != null && updates.snapshot().available() ? "Update ready · hold orb" : "Tap to talk"); orb.setMode(VoiceOrbView.Mode.IDLE); orb.clearAudio();
        } else if (flow.auth() == WatchFlow.Auth.UNAVAILABLE) {
            setVoiceText("Reconnecting"); orb.setMode(VoiceOrbView.Mode.CONNECTING); orb.clearAudio();
        } else {
            setVoiceText("Getting ready"); orb.setMode(VoiceOrbView.Mode.CONNECTING); orb.clearAudio();
        }
        String description = requested ? "End voice. " + shownTitle : flow.screen() == WatchFlow.Screen.ORB ? "Start voice. Hold for account and updates" : "Preparing voice";
        if (!description.contentEquals(orb.getContentDescription())) orb.setContentDescription(description);
    }

    private void setVoiceText(String title) {
        if (title.equals(shownTitle)) return;
        boolean animate = foreground && shownScreen == WatchFlow.Screen.ORB && !shownTitle.isEmpty() && android.animation.ValueAnimator.areAnimatorsEnabled();
        shownTitle = title;
        phase.animate().cancel(); phase.setText(title);
        boolean announce = "Thinking".equals(title) || "Searching".equals(title) || "Reconnecting".equals(title);
        phase.setAccessibilityLiveRegion(announce ? View.ACCESSIBILITY_LIVE_REGION_POLITE : View.ACCESSIBILITY_LIVE_REGION_NONE);
        phase.setAlpha(animate ? .35f : 1); phase.setTranslationY(animate ? dp(3) : 0);
        if (animate) {
            phase.animate().alpha(1).translationY(0).setDuration(160).start();
        }
    }

    private void applyScreen(boolean animate) {
        WatchFlow.Screen next = flow.screen();
        boolean browserShown = next == WatchFlow.Screen.SIGN_IN || next == WatchFlow.Screen.BROWSER;
        boolean orbShown = next == WatchFlow.Screen.ORB;
        orb.setEnabled(orbShown); orb.setClickable(orbShown);
        boolean changed = shownScreen != next; shownScreen = next;
        overlay.setVisibility(orbShown ? View.VISIBLE : View.GONE);
        browserChrome.setVisibility(browserShown ? View.VISIBLE : View.GONE);
        browserTitle.setVisibility(browserShown ? View.VISIBLE : View.GONE);
        gate.setVisibility(!browserShown && !orbShown ? View.VISIBLE : View.GONE);
        if (!browserShown) pageProgress.setVisibility(View.GONE);
        browserTitle.setText(next == WatchFlow.Screen.SIGN_IN
            ? flow.auth() == WatchFlow.Auth.VERIFICATION ? "Complete the website check" : "Sign in to ChatGPT"
            : "Your ChatGPT account");
        browserAction.setText(next == WatchFlow.Screen.BROWSER ? "Done" : "Reload");
        browserBack.setEnabled(canGoBack); browserBack.setAlpha(canGoBack ? 1 : .45f);
        host.setText(WatchWebPolicy.displayHost(location));
        if (changed) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) browser.getLayoutParams();
            if (browserShown) params.setMargins(dp(23), dp(42), dp(23), dp(69)); else params.setMargins(0, 0, 0, 0);
            browser.setLayoutParams(params);
        }
        if (next == WatchFlow.Screen.CHECKING) {
            gateTitle.setText("Welcome back"); gateDetail.setText("Checking your ChatGPT session");
            gateProgress.setVisibility(View.VISIBLE); retry.setVisibility(View.GONE); signIn.setVisibility(View.GONE);
        } else if (next == WatchFlow.Screen.ERROR) {
            gateTitle.setText("Let’s reconnect"); gateProgress.setVisibility(View.GONE);
            retry.setVisibility(View.VISIBLE); signIn.setVisibility(View.VISIBLE);
        }
        updateWindowFlags();
        if (ambient) { renderAmbient(); return; }
        if (!changed) return;
        if (browserShown) { browser.requestFocus(); if (session != null) session.setFocused(true); }
        if (orbShown) {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(browser.getWindowToken(), 0);
            orb.requestFocus();
            overlay.setAlpha(1); // The website stays covered throughout the native transition.
            if (animate && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                orb.setAlpha(0); orb.setScaleX(.96f); orb.setScaleY(.96f);
                orb.animate().alpha(1).scaleX(1).scaleY(1).setDuration(240).start();
            } else { orb.setAlpha(1); orb.setScaleX(1); orb.setScaleY(1); }
        } else { orb.animate().cancel(); orb.setAlpha(1); orb.setScaleX(1); orb.setScaleY(1); }
    }
    private void updateWindowFlags() {
        if (isBrowserScreen()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (foreground && !ambient && isBrowserScreen()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void showFailure(String message) {
        if (requested) { requested = false; closeBrowser(); }
        gateDetail.setText(message); flow.failure(); applyScreen(false);
    }
    private void browserExited(GeckoSession source) {
        if (source != session) return;
        requested = false; closeBrowser(); showFailure("The browser stopped. Your saved sign-in is still on this watch.");
    }
    private void retry() {
        requested = false; closeBrowser(); flow.checking(hadAccount()); applyScreen(false);
        openBrowser(hadAccount() ? HOME : LOGIN);
    }
    private void restartSignIn() {
        requested = false; closeBrowser(); flow.signIn(); rememberAccount(false); applyScreen(false); openBrowser(LOGIN);
    }
    private void showAccount() {
        if (requested) { requested = false; closeBrowser(); openBrowser(HOME); }
        flow.openBrowser(System.currentTimeMillis()); applyScreen(false);
        if (session == null) openBrowser(flow.signedIn(System.currentTimeMillis()) ? HOME : LOGIN);
    }
    private void showUpdates() { startActivityForResult(new android.content.Intent(this, WatchUpdatesActivity.class), 8108); }
    @Override protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 8108 && resultCode == RESULT_OK && data != null && data.getBooleanExtra("account", false)) {
            accountRequested = true;
            handler.post(this::showAccount);
        }
    }
    private void browserAction() {
        if (flow.screen() == WatchFlow.Screen.BROWSER && flow.signedIn(System.currentTimeMillis())) {
            flow.returnToOrb(System.currentTimeMillis()); applyScreen(true); send("checkAccount"); return;
        }
        if (session == null) { retry(); return; }
        session.reload(); send("checkAccount");
    }
    private void endVoice() {
        assistantLaunchPending = false;
        requested = false; startDispatched = false; send("end"); closeBrowser(); lastState = "LOADING"; muted = false;
        updateWindowFlags(); renderVoice(); openBrowser(flow.signedIn(System.currentTimeMillis()) ? HOME : LOGIN);
    }
    private void closeBrowser() {
        WatchVoiceService.stop(this); browserSleeping = false;
        ++generation; handler.removeCallbacksAndMessages(null);
        stopPresentation();
        startDispatched = false;
        port = null; rtcConnected = false; observerReady = false; documentVisible = false;
        microphoneActive = false; peerState = "UNAVAILABLE"; observerStatus = "INITIALIZING"; webActivity = "NONE"; snapshotAt = -1;
        sentPackets = 0; receivedPackets = 0;
        GeckoSession closing = session; session = null;
        if (closing != null) { browser.releaseSession(); closing.setActive(false); closing.close(); }
    }
    @Override public void onBackPressed() {
        if (flow.screen() == WatchFlow.Screen.BROWSER) { flow.returnToOrb(System.currentTimeMillis()); applyScreen(true); }
        else if (flow.screen() == WatchFlow.Screen.SIGN_IN && canGoBack && session != null) session.goBack();
        else super.onBackPressed();
    }

    String diagnosticState() { return lastState; }
    boolean diagnosticEngineReady() { return extensionReady && session != null; }
    boolean diagnosticVisible() { return documentVisible; }
    boolean diagnosticObserverReady() { return observerReady; }
    long diagnosticSentPackets() { return sentPackets; }
    long diagnosticReceivedPackets() { return receivedPackets; }
    WatchFlow.Screen diagnosticScreen() { return flow.screen(); }
    WatchFlow.Auth diagnosticAuth() { return flow.auth(); }
    boolean diagnosticOrbVisible() { return overlay.getVisibility() == View.VISIBLE; }
    boolean diagnosticSignInVisible() { return flow.screen() == WatchFlow.Screen.SIGN_IN && browserChrome.getVisibility() == View.VISIBLE; }
    String diagnosticVoiceTitle() { return shownTitle; }
    VoicePresentation.Phase diagnosticVoicePhase() { return presentation.phase(SystemClock.elapsedRealtime()); }
    float diagnosticOutputLevel() { return presentation.output(SystemClock.elapsedRealtime()); }
    VoiceOrbView diagnosticOrb() { return orb; }
    boolean diagnosticVoiceRequested() { return requested; }
    boolean diagnosticAmbient() { return ambient; }
    boolean diagnosticBrowserSleeping() { return browserSleeping; }
    String diagnosticClock() { return clockText.getText().toString(); }
    boolean diagnosticAssistantPending() { return assistantLaunchPending; }
}
