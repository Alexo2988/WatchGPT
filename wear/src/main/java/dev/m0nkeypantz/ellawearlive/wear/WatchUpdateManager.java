package dev.m0nkeypantz.ellawearlive.wear;

import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;

/** App-private update state; independent of browser cookies, account and voice. */
final class WatchUpdateManager {
    enum State { IDLE, CHECKING, AVAILABLE, DOWNLOADING, VERIFYING, READY, INSTALLING, CONFIRM, ERROR }
    interface Listener { void changed(); }
    record Snapshot(State state, String message, String version, int progress, boolean available) {}
    record Release(long code, String version, int minSdk, String abi, String url, long bytes, String hash, String json) {}
    private static WatchUpdateManager instance;
    static synchronized WatchUpdateManager get(Context context) {
        if (instance == null) instance = new WatchUpdateManager(context.getApplicationContext());
        return instance;
    }
    private final Context context;
    private final SharedPreferences prefs;
    private final DownloadManager downloads;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Listener> listeners = new CopyOnWriteArraySet<>();
    private volatile Snapshot snapshot = new Snapshot(State.IDLE, "Check for updates", "", -1, false);
    private volatile Release release;
    private volatile boolean checking, verifying, installing, recoveringInstaller;
    private volatile boolean initialized;
    private volatile long activeId = -1;
    private WatchUpdateManager(Context c) {
        context = c; prefs = c.getSharedPreferences("watch_updates", Context.MODE_PRIVATE);
        downloads = (DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);
        activeId = prefs.getLong("download_id", -1);
        worker.execute(() -> {
            boolean resumeDownload = false;
            try {
                release = parse(prefs.getString(activeId >= 0 ? "download_manifest" : "manifest", ""));
                if (release.code <= installedCode()) { clearDownload(); prefs.edit().remove("install_error").apply(); release = null; set(State.IDLE, "You're up to date", -1); }
                else if (activeId >= 0) { resumeDownload = !recoverInstaller(); }
                else set(State.AVAILABLE, "Update available", -1);
            } catch (Exception ignored) { if (activeId >= 0) clearDownload(); }
            finally { initialized = true; }
            if (resumeDownload) refresh();
        });
    }
    Snapshot snapshot() { return snapshot; }
    void addListener(Listener l) { listeners.add(l); }
    void removeListener(Listener l) { listeners.remove(l); }
    private void set(State state, String message, int progress) {
        Release r = release;
        snapshot = new Snapshot(state, message, r == null ? "" : r.version, progress, r != null && r.code > installedCode());
        main.post(() -> { for (Listener l : listeners) l.changed(); });
    }
    long installedCode() {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).getLongVersionCode(); }
        catch (PackageManager.NameNotFoundException impossible) { return Long.MAX_VALUE; }
    }
    String installedVersion() {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException impossible) { return ""; }
    }
    void check(boolean manual) { check(manual, null); }
    synchronized void check(boolean manual, Runnable finished) {
        if (checking || activeId >= 0 || installing || (!manual && !WatchUpdatePolicy.checkDue(System.currentTimeMillis(), prefs.getLong("checked", 0)))) {
            if (finished != null) main.post(finished); return;
        }
        checking = true;
        worker.execute(() -> {
            try {
                set(State.CHECKING, "Checking for updates", -1);
                HttpURLConnection connection = (HttpURLConnection)new URL(WatchUpdatePolicy.FEED).openConnection();
                connection.setConnectTimeout(12000); connection.setReadTimeout(15000); connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept", "application/json");
                String json;
                try {
                    if (connection.getResponseCode() != 200) throw new IOException("Update feed is unavailable");
                    try (InputStream input = connection.getInputStream()) {
                        ByteArrayOutputStream body = new ByteArrayOutputStream(); byte[] buffer = new byte[4096];
                        for (int n; (n = input.read(buffer)) != -1;) {
                            if (body.size() + n > 65536) throw new IOException("Invalid update feed");
                            body.write(buffer, 0, n);
                        }
                        json = body.toString("UTF-8");
                    }
                } finally { connection.disconnect(); }
                Release found = parse(json);
                prefs.edit().putString("manifest", json).putLong("checked", System.currentTimeMillis()).apply();
                release = found.code > installedCode() ? found : null;
                set(release == null ? State.IDLE : State.AVAILABLE, release == null ? "You're up to date" : "Update available", -1);
            } catch (Exception failure) { set(State.ERROR, "Couldn't check. Try again when connected.", -1); }
            finally { checking = false; if (finished != null) main.post(finished); }
        });
    }
    Release parse(String json) throws Exception {
        if (json.length() > 65536) throw new IOException("Invalid manifest");
        JSONObject value = new JSONObject(json);
        if (value.getInt("schemaVersion") != 1) throw new IOException("Unsupported update feed");
        String abi = WatchUpdatePolicy.selectAbi(Build.SUPPORTED_ABIS, Process.is64Bit());
        JSONArray assets = value.getJSONArray("assets");
        if (assets.length() < 1 || assets.length() > 3) throw new IOException("Invalid assets");
        Release found = null; Set<String> seen = new HashSet<>();
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String assetAbi = a.getString("abi");
            if (!seen.add(assetAbi)) throw new IOException("Duplicate architecture");
            WatchUpdatePolicy.validate(value.getString("appId"), value.getLong("versionCode"), value.getString("versionName"), value.getInt("minSdk"),
                assetAbi, a.getString("url"), a.getLong("sizeBytes"), a.getString("sha256"));
            if (assetAbi.equals(abi)) found = new Release(value.getLong("versionCode"), value.getString("versionName"), value.getInt("minSdk"),
                abi, a.getString("url"), a.getLong("sizeBytes"), a.getString("sha256"), json);
        }
        if (found == null || found.minSdk > Build.VERSION.SDK_INT) throw new IOException("No compatible watch update");
        return found;
    }
    synchronized void download() {
        if (activeId >= 0 || checking || installing || release == null || release.code <= installedCode()) return;
        Release r = release;
        try {
            File file = apkFile(r); File directory = file.getParentFile();
            if (directory == null || (!directory.isDirectory() && !directory.mkdirs())) throw new IOException("Storage unavailable");
            if (directory.getUsableSpace() < r.bytes * 2 + 80_000_000) { set(State.ERROR, "Free some watch storage, then try again.", -1); return; }
            if (file.exists() && !file.delete()) throw new IOException("Old download unavailable");
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(r.url))
                .setTitle("WatchGPT " + r.version).setDescription("Watch app update")
                .setDestinationUri(Uri.fromFile(file)).setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            activeId = downloads.enqueue(request);
            prefs.edit().putLong("download_id", activeId).putString("download_manifest", r.json).remove("install_error").commit();
            set(State.DOWNLOADING, "Downloading update", 0);
        } catch (Exception failed) { set(State.ERROR, "Couldn't start download. Try again.", -1); }
    }
    File apkFile(Release r) throws IOException {
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) throw new IOException("Storage unavailable");
        return new File(directory, "ella-watch-" + r.code + "-" + r.abi + ".apk");
    }
    void refresh() {
        if (!initialized) return;
        if (recoveringInstaller && recoverInstaller()) return;
        long id = activeId;
        if (id < 0 || verifying || installing || snapshot.state == State.READY || snapshot.state == State.CONFIRM) return;
        try (Cursor cursor = downloads.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) { clearDownload(); set(State.ERROR, "Download disappeared. Try again.", -1); return; }
            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_SUCCESSFUL) { verifyDownloaded(id); return; }
            if (status == DownloadManager.STATUS_FAILED) { clearDownload(); set(State.ERROR, "Download failed. Check storage and connection.", -1); return; }
            long done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            Release r = release;
            set(State.DOWNLOADING, status == DownloadManager.STATUS_PAUSED ? "Waiting for connection" : "Downloading update", r == null ? -1 : (int)Math.min(100, done * 100 / r.bytes));
        } catch (Exception unavailable) { set(State.ERROR, "Couldn't read download. Try again.", -1); }
    }
    private synchronized void verifyDownloaded(long id) {
        if (verifying || activeId != id) return;
        verifying = true; Release r = release;
        worker.execute(() -> {
            try {
                set(State.VERIFYING, "Checking download", -1); verifyApk(apkFile(r), r);
                if (id == activeId) set(State.READY, prefs.getString("install_error", "Ready to install"), 100);
            } catch (Exception invalid) {
                if (id == activeId) { clearDownload(); set(State.ERROR, "Download verification failed. Download again.", -1); }
            } finally { verifying = false; }
        });
    }
    void verifyApk(File file, Release r) throws Exception {
        if (r == null || r.code <= installedCode() || file.length() != r.bytes) throw new IOException("Wrong size or version");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) { byte[] buffer = new byte[256 * 1024]; for (int n; (n = in.read(buffer)) != -1;) digest.update(buffer, 0, n); }
        if (!hex(digest.digest()).equals(r.hash)) throw new IOException("Wrong hash");
        PackageManager pm = context.getPackageManager();
        PackageInfo apk = pm.getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo own = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (apk == null || !context.getPackageName().equals(apk.packageName) || apk.getLongVersionCode() != r.code
            || !r.version.equals(apk.versionName) || apk.applicationInfo == null || apk.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT
            || apk.signingInfo == null || own.signingInfo == null
            || !signers(apk).equals(signers(own))) throw new IOException("Wrong application or signing identity");
        Set<String> abis = new HashSet<>();
        try (ZipFile zip = new ZipFile(file)) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) { String name = entries.nextElement().getName(); if (name.startsWith("lib/") && name.endsWith(".so")) abis.add(name.split("/")[1]); }
        }
        if (!abis.equals(Set.of(r.abi))) throw new IOException("Wrong architecture");
    }
    private static Set<String> signers(PackageInfo info) throws Exception {
        Set<String> values = new HashSet<>();
        for (var sig : info.signingInfo.getApkContentsSigners()) values.add(hex(MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())));
        if (values.isEmpty()) throw new IOException("Unsigned application");
        return values;
    }
    private static String hex(byte[] data) { StringBuilder out = new StringBuilder(); for (byte b : data) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255)); return out.toString(); }
    boolean mayInstall() { return context.getPackageManager().canRequestPackageInstalls(); }
    Intent permissionIntent() { return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.getPackageName())); }
    PendingIntent confirmationAction() {
        int id = prefs.getInt("session_id", -1);
        if (id < 0) return null;
        return PendingIntent.getActivity(context, id, new Intent(context, WatchUpdateConfirmActivity.class), PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
    }
    synchronized void install() {
        if (installing || release == null || snapshot.state != State.READY) return;
        if (!mayInstall()) { set(State.READY, "Allow WatchGPT to install updates first", 100); return; }
        installing = true; Release r = release; long id = activeId;
        worker.execute(() -> {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller(); int sessionId = -1;
            try {
                set(State.INSTALLING, "Preparing update", -1); File file = apkFile(r); verifyApk(file, r);
                if (id != activeId) throw new IOException("Cancelled");
                int previousSession = prefs.getInt("session_id", -1);
                if (previousSession >= 0 && installer.getSessionInfo(previousSession) != null) installer.abandonSession(previousSession);
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(context.getPackageName()); params.setSize(r.bytes);
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE);
                sessionId = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                    try (InputStream in = new FileInputStream(file); OutputStream out = session.openWrite("base.apk", 0, r.bytes)) {
                        byte[] buffer = new byte[256 * 1024]; for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n); session.fsync(out);
                    }
                    Intent callback = new Intent(context, WatchUpdateReceiver.class).setAction("dev.m0nkeypantz.ellawearlive.UPDATE_RESULT");
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent pending = PendingIntent.getBroadcast(context, sessionId, callback, flags);
                    prefs.edit().putInt("session_id", sessionId).putString("install_state", "committing").remove("install_error").commit();
                    session.commit(pending.getIntentSender());
                }
                if (installing) set(State.INSTALLING, "Installing. WatchGPT will close briefly.", -1);
            } catch (Exception failed) {
                if (sessionId >= 0) try { installer.abandonSession(sessionId); } catch (Exception ignored) {}
                prefs.edit().remove("session_id").apply(); installing = false; set(State.READY, "Couldn't install. Try again.", 100);
            }
        });
    }
    void installResult(Intent intent, Runnable completed) {
        worker.execute(() -> { try { handleInstallResult(intent); } finally { completed.run(); } });
    }
    private synchronized void handleInstallResult(Intent intent) {
        int sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        if (sessionId != prefs.getInt("session_id", -2)) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        recoveringInstaller = false;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = Build.VERSION.SDK_INT >= 33 ? intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                Intent proxy = new Intent(context, WatchUpdateConfirmActivity.class).putExtra("confirmation", confirmation).putExtra("session_id", sessionId);
                PendingIntent.getActivity(context, sessionId, proxy, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            }
            prefs.edit().putString("install_state", "confirm").commit();
            installing = false; set(State.CONFIRM, "Confirm the update on your watch", -1);
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            prefs.edit().remove("install_error").apply(); clearDownload(); release = null; installing = false; set(State.IDLE, "Update installed", -1);
        } else {
            PendingIntent action = confirmationAction(); if (action != null) action.cancel(); installing = false;
            String message = status == PackageInstaller.STATUS_FAILURE_STORAGE ? "Not enough watch storage to install." : "Update wasn't installed. Tap Install to retry.";
            prefs.edit().putString("install_error", message).putString("install_state", "failed").apply(); set(State.READY, message, 100);
        }
    }
    /** Reconcile system-owned sessions before enabling another install. Confirmation lives in a
     * system PendingIntent, so app process death cannot discard it or create a duplicate session. */
    private synchronized boolean recoverInstaller() {
        int id = prefs.getInt("session_id", -1);
        if (id < 0) { recoveringInstaller = false; return false; }
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionInfo info = installer.getSessionInfo(id);
        if (info != null && "confirm".equals(prefs.getString("install_state", ""))) {
            installing = false; recoveringInstaller = false;
            set(State.CONFIRM, confirmationAction() == null ? "Confirmation expired. Cancel install to retry." : "Confirm the update on your watch", -1);
            return true;
        }
        if (info != null && (info.isActive() || info.isSealed())) {
            recoveringInstaller = true; installing = true; set(State.INSTALLING, "Finishing watch update", -1); return true;
        }
        if (info != null) {
            try { installer.abandonSession(id); }
            catch (RuntimeException busy) { recoveringInstaller = true; installing = true; set(State.INSTALLING, "Finishing watch update", -1); return true; }
        }
        prefs.edit().remove("session_id").apply(); installing = false; recoveringInstaller = false;
        return false;
    }
    synchronized void cancel() {
        if (installing) return;
        int sessionId = prefs.getInt("session_id", -1);
        if (sessionId >= 0) {
            try { context.getPackageManager().getPackageInstaller().abandonSession(sessionId); }
            catch (Exception busy) { set(State.INSTALLING, "Finishing watch update", -1); recoveringInstaller = true; installing = true; return; }
            PendingIntent confirmation = confirmationAction(); if (confirmation != null) confirmation.cancel();
            prefs.edit().remove("session_id").remove("install_state").remove("install_error").apply();
            set(State.READY, "Install cancelled. Download is still ready.", 100); return;
        }
        clearDownload(); set(release == null ? State.IDLE : State.AVAILABLE, "Download cancelled", -1);
    }
    private synchronized void clearDownload() {
        long old = activeId; activeId = -1;
        PendingIntent confirmation = confirmationAction(); if (confirmation != null) confirmation.cancel();
        if (old >= 0) try { downloads.remove(old); } catch (Exception ignored) {}
        prefs.edit().remove("download_id").remove("download_manifest").remove("session_id").remove("install_state").apply();
    }
}
