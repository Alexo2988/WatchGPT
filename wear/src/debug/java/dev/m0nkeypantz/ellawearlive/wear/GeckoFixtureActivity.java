package dev.m0nkeypantz.ellawearlive.wear;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;

/** Debug-only attached GeckoView fixture for local microphone and loopback WebRTC proof. */
public final class GeckoFixtureActivity extends Activity {
    private static final String EXTENSION = "ella-watch-fixture@local", HOST = "ellaWatchFixture";
    private GeckoView view;
    private View cover, start;
    private GeckoSession session;
    private WebExtension.Port port;
    private ServerSocket server;
    private String localOrigin;
    private int generation;
    private volatile boolean foreground, userStart, engineReady, documentVisible, captureGranted, rtcConnected, closed;
    private volatile long sentPackets, receivedPackets;
    private volatile double inputLevel = Double.NaN, outputLevel = Double.NaN, peakOutputLevel;
    private volatile long meterSamples;
    private volatile String fixtureState = "LOADING";
    private volatile String httpStage = "HTTP_IDLE";
    private volatile long httpAccepted, httpHeaders, httpResponses, httpFailures;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setTurnScreenOn(true);
        FrameLayout root = new FrameLayout(this);
        view = new GeckoView(this); root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        TextView coverText = new TextView(this); cover = coverText; cover.setBackgroundColor(Color.BLACK); coverText.setTextColor(Color.WHITE);
        coverText.setText("Synthetic local media fixture"); coverText.setGravity(android.view.Gravity.CENTER); cover.setClickable(true);
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1)); // Gecko stays attached and the page remains visible.
        Button startButton = new Button(this); start = startButton; startButton.setText("Start fixture"); start.setOnClickListener(ignored -> startFixture());
        root.addView(start, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
        setContentView(root);
    }
    @Override protected void onStart() { super.onStart(); foreground = true; open(); }
    @Override protected void onStop() { foreground = false; userStart = false; close(); closeServer(); super.onStop(); }
    @Override protected void onDestroy() { closeServer(); super.onDestroy(); }

    private void open() {
        if (session != null) return;
        final int attempt = ++generation;
        closed = false;
        try {
            final ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            server = listener;
            localOrigin = "http://127.0.0.1:" + listener.getLocalPort();
            httpStage = "HTTP_LISTENING";
            new Thread(() -> serve(listener), "ella-watch-fixture-http").start();
            GeckoRuntime runtime = WatchBrowser.get(this);
            fixtureState = "EXTENSION_LOADING";
            runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/", EXTENSION).accept(extension -> runOnUiThread(() -> {
                if (!foreground || attempt != generation) return;
                fixtureState = "ENGINE_OPENING";
                GeckoSession created = new GeckoSession(new GeckoSessionSettings.Builder().allowJavascript(true).build());
                session = created; engineReady = true;
                created.setPermissionDelegate(permissionDelegate);
                created.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
                    @Override public void onConnect(WebExtension.Port candidate) {
                        if (candidate.sender.session != created || !candidate.sender.isTopLevel() || !isLocal(candidate.sender.url)) { candidate.disconnect(); return; }
                        port = candidate; candidate.setDelegate(portDelegate);
                    }
                }, HOST);
                created.open(runtime); view.setSession(created); created.setActive(true); created.setFocused(true);
                created.loadUri(localOrigin + "/");
            }), ignored -> runOnUiThread(() -> { if (attempt == generation) { fixtureState = "EXTENSION_FAILED"; closeServer(); } }));
        } catch (Exception ignored) { fixtureState = "ENGINE_FAILED"; closeServer(); }
    }
    private void serve(ServerSocket listener) {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept(); InputStream input = socket.getInputStream(); OutputStream output = socket.getOutputStream()) {
                httpAccepted++; httpStage = "HTTP_ACCEPTED";
                socket.setSoTimeout(5000);
                if (!readHeader(input)) { httpFailures++; httpStage = "HTTP_REQUEST_INCOMPLETE"; continue; }
                httpHeaders++; httpStage = "HTTP_HEADER_READ";
                byte[] body = "<!doctype html><meta charset=utf-8><title>Local Gecko fixture</title>".getBytes(StandardCharsets.UTF_8);
                output.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; media-src 'self' blob:\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                output.write(body); output.flush(); httpResponses++; httpStage = "HTTP_RESPONSE_SENT";
            } catch (java.io.IOException ignored) {
                if (listener.isClosed()) break;
                httpFailures++; httpStage = "HTTP_CONNECTION_FAILED";
            }
        }
        if (listener.isClosed() && server == listener) httpStage = "HTTP_LISTENER_CLOSED";
    }
    private boolean readHeader(InputStream input) throws java.io.IOException {
        byte[] ending = { '\r', '\n', '\r', '\n' }; int matched = 0;
        for (int count = 0; count < 8192; count++) {
            int next = input.read(); if (next < 0) return false;
            if ((byte) next == ending[matched]) { if (++matched == ending.length) return true; }
            else matched = (byte) next == ending[0] ? 1 : 0;
        }
        return false;
    }
    private boolean isLocal(String uri) { return localOrigin != null && uri != null && uri.startsWith(localOrigin + "/"); }
    private boolean allowCapture(String uri, boolean hasVideo) {
        return foreground && userStart && !hasVideo && isLocal(uri) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    private final GeckoSession.PermissionDelegate permissionDelegate = new GeckoSession.PermissionDelegate() {
        @Override public void onAndroidPermissionsRequest(GeckoSession source, String[] requested, Callback callback) {
            if (source != session || requested == null || requested.length != 1 || !Manifest.permission.RECORD_AUDIO.equals(requested[0]) || !allowCapture(localOrigin + "/", false)) callback.reject(); else callback.grant();
        }
        @Override public void onMediaPermissionRequest(GeckoSession source, String uri, MediaSource[] video, MediaSource[] audio, MediaCallback callback) {
            if (source != session || audio == null || !allowCapture(uri, video != null && video.length != 0)) { callback.reject(); return; }
            for (MediaSource item : audio) if (item.type == MediaSource.TYPE_AUDIO && item.source == MediaSource.SOURCE_MICROPHONE) { captureGranted = true; callback.grant((MediaSource) null, item); return; }
            callback.reject();
        }
        @Override public org.mozilla.geckoview.GeckoResult<Integer> onContentPermissionRequest(GeckoSession source, ContentPermission permission) {
            boolean allow = source == session && foreground && userStart && isLocal(permission.uri) &&
                (permission.permission == PERMISSION_AUTOPLAY_AUDIBLE || permission.permission == PERMISSION_AUTOPLAY_INAUDIBLE);
            return org.mozilla.geckoview.GeckoResult.fromValue(allow ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
        }
    };
    private final WebExtension.PortDelegate portDelegate = new WebExtension.PortDelegate() {
        @Override public void onPortMessage(Object message, WebExtension.Port source) {
            if (source != port || !(message instanceof JSONObject)) return;
            JSONObject state = (JSONObject) message;
            String nextState = state.optString("state", "UNKNOWN");
            if (!"METER".equals(nextState)) fixtureState = nextState;
            documentVisible = state.optBoolean("visible", documentVisible); captureGranted |= state.optBoolean("capture"); rtcConnected = state.optBoolean("connected", rtcConnected);
            sentPackets = Math.max(0, state.optLong("sent")); receivedPackets = Math.max(0, state.optLong("received"));
            if (state.has("outputLevel")) {
                inputLevel = state.optDouble("inputLevel", Double.NaN); outputLevel = state.optDouble("outputLevel", Double.NaN);
                if (Double.isFinite(outputLevel)) peakOutputLevel = Math.max(peakOutputLevel, outputLevel);
                meterSamples++;
            }
        }
        @Override public void onDisconnect(WebExtension.Port source) { if (source == port) port = null; }
    };
    private void startFixture() {
        if (foreground && port != null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) try {
            userStart = true; port.postMessage(new JSONObject().put("action", "start"));
        } catch (org.json.JSONException ignored) { userStart = false; }
    }
    private void toneCommand(String action) {
        if (!foreground || port == null) return;
        if ("startTone".equals(action)) userStart = true;
        try { port.postMessage(new JSONObject().put("action", action)); }
        catch (org.json.JSONException ignored) { userStart = false; }
    }
    private void close() { ++generation; WebExtension.Port oldPort = port; port = null; if (oldPort != null) oldPort.disconnect(); GeckoSession old = session; session = null; if (old != null) { view.releaseSession(); old.setActive(false); old.close(); } closed = true; }
    private void closeServer() { if (server != null) try { server.close(); } catch (Exception ignored) {} server = null; }

    boolean diagnosticEngineReady() { return engineReady && session != null && port != null; }
    boolean diagnosticDocumentVisible() { return documentVisible; }
    boolean diagnosticCaptureGranted() { return captureGranted; }
    boolean diagnosticRtcConnected() { return rtcConnected; }
    long diagnosticSentPackets() { return sentPackets; }
    long diagnosticReceivedPackets() { return receivedPackets; }
    boolean diagnosticClosed() { return closed; }
    String diagnosticLocalUri() { return localOrigin + "/"; }
    boolean diagnosticCaptureAllowed(String uri, boolean hasVideo) { return allowCapture(uri, hasVideo); }
    void diagnosticUserStart() { startFixture(); }
    void diagnosticToneStart() { cover.setVisibility(View.GONE); start.setVisibility(View.GONE); toneCommand("startTone"); }
    void diagnosticToneHigh() { toneCommand("toneHigh"); }
    void diagnosticToneSilence() { toneCommand("silence"); }
    void diagnosticClosePeers() { toneCommand("closePeers"); }
    double diagnosticOutputLevel() { return outputLevel; }
    double diagnosticInputLevel() { return inputLevel; }
    double diagnosticPeakOutputLevel() { return peakOutputLevel; }
    long diagnosticMeterSamples() { return meterSamples; }
    String diagnosticFixtureState() { return fixtureState; }
    String diagnosticEngineStage() { return fixtureState + " engine=" + engineReady + " session=" + (session != null) + " port=" + (port != null); }
    String diagnosticHttpStage() { return httpStage + " accepted=" + httpAccepted + " headers=" + httpHeaders + " responses=" + httpResponses + " failures=" + httpFailures; }
}
