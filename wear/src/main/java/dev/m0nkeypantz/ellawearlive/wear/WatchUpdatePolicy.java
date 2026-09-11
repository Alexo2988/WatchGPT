package dev.m0nkeypantz.ellawearlive.wear;

import java.net.URI;
import java.util.Set;

/** Pure policy shared by manifest parsing and the final install check. */
final class WatchUpdatePolicy {
    static final String APP_ID = "dev.m0nkeypantz.ellawearlive";
    static final String ORIGIN = "https://github.com";
    static final String FEED = "https://raw.githubusercontent.com/m0nkeypantz/WatchGPT/main/release-manifest.json";
    static final long MAX_APK = 600_000_000;
    static final Set<String> ABIS = Set.of("arm64-v8a", "armeabi-v7a", "x86_64");
    static void validate(String appId, long version, String name, int minSdk, String abi, String url, long size, String hash) {
        if (!APP_ID.equals(appId) || version < 1 || version > 999_999_999 || name == null || !name.matches("\\d+\\.\\d+\\.\\d+")
            || minSdk < 30 || !ABIS.contains(abi) || size <= 0 || size > MAX_APK || hash == null || !hash.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("Invalid release");
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || !"github.com".equals(uri.getHost()) || uri.getPort() != -1
            || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
            || !("/m0nkeypantz/WatchGPT/releases/download/v" + name + "/WatchGPT-" + name + "-" + abi + ".apk").equals(uri.getRawPath()))
            throw new IllegalArgumentException("Invalid download address");
    }
    static String selectAbi(String[] supported, boolean is64Bit) {
        for (String abi : supported) if (ABIS.contains(abi) && (abi.contains("64") == is64Bit)) return abi;
        throw new IllegalArgumentException("This watch architecture is unsupported");
    }
    static boolean checkDue(long now, long last) { return last <= 0 || now < last || now - last >= 6 * 60 * 60 * 1000L; }
}
