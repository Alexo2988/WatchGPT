package dev.m0nkeypantz.ellawearlive.wear;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/** Navigation and capture are separate: only ChatGPT may capture the watch microphone. */
final class WatchWebPolicy {
    private static final Set<String> SIGN_IN_HOSTS = Set.of("chatgpt.com", "auth.openai.com",
        "auth0.openai.com", "accounts.google.com", "appleid.apple.com", "login.microsoftonline.com", "login.live.com");
    static String secureHost(String address) {
        try {
            URI uri = URI.create(address);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getHost() == null) return "";
            return uri.getHost().toLowerCase(Locale.ROOT);
        } catch (RuntimeException invalid) { return ""; }
    }
    static boolean mayNavigate(String address) { return SIGN_IN_HOSTS.contains(secureHost(address)); }
    static boolean isChatGpt(String address) { return "chatgpt.com".equals(secureHost(address)); }
    static boolean isAuthenticationPage(String address) {
        if (!mayNavigate(address)) return false;
        if (!isChatGpt(address)) return true;
        try { String path = URI.create(address).getPath(); return path != null && (path.equals("/auth") || path.startsWith("/auth/")); }
        catch (RuntimeException invalid) { return false; }
    }
    static boolean mayCapture(String address, boolean foreground, boolean requested, boolean granted) {
        return isChatGpt(address) && foreground && requested && granted;
    }
    static String displayHost(String address) {
        String host = secureHost(address);
        return host.isEmpty() ? "Unsupported address" : host;
    }
    private WatchWebPolicy() {}
}
