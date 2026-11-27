package dev.watch8lab.browser;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

final class OriginPolicy {
    private static final Set<String> ALLOWED = Set.of(
        "chatgpt.com", "auth.openai.com", "auth0.openai.com",
        "accounts.google.com", "appleid.apple.com",
        "login.microsoftonline.com", "login.live.com");

    static String host(String raw) {
        try {
            URI u = URI.create(raw);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getUserInfo() != null
                    || u.getHost() == null || (u.getPort() != -1 && u.getPort() != 443))
                return "";
            return u.getHost().toLowerCase(Locale.ROOT);
        } catch (RuntimeException invalid) { return ""; }
    }

    static boolean navigation(String raw) { return ALLOWED.contains(host(raw)); }

    static boolean chatPage(String raw) {
        if (!"chatgpt.com".equals(host(raw))) return false;
        String p = URI.create(raw).getPath();
        return p != null && !p.equals("/auth") && !p.startsWith("/auth/");
    }

    // A personal Dot link stays on the device; never store query/fragment or credentials.
    static String dotUrl(String raw) {
        if (!"chatgpt.com".equals(host(raw))) return "";
        URI u = URI.create(raw);
        String p = u.getRawPath();
        if (p == null || !p.matches("/dots/[A-Za-z0-9._~-]{1,256}/?")) return "";
        if (p.endsWith("/")) p = p.substring(0,p.length()-1);
        if (p.endsWith("/.") || p.endsWith("/..")) return "";
        return "https://chatgpt.com" + p;
    }

    static boolean sameDot(String raw, String saved) {
        String a=dotUrl(raw), b=dotUrl(saved);
        return !a.isEmpty() && a.equals(b);
    }

    static boolean capture(String raw, String current, boolean foreground, boolean armed, boolean permission) {
        return foreground && armed && permission && chatPage(raw) && chatPage(current);
    }

    private OriginPolicy() {}
}
