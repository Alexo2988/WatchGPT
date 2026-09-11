package dev.m0nkeypantz.ellawearlive.wear;

/** Authentication owns the top-level screen; voice controls cannot imply account identity. */
final class WatchFlow {
    enum Screen { CHECKING, SIGN_IN, ORB, BROWSER, ERROR }
    enum Auth { CHECKING, SIGNED_IN, SIGNED_OUT, VERIFICATION, UNAVAILABLE }
    private Screen screen;
    private Auth auth = Auth.CHECKING;
    private long verifiedUntil;
    private boolean verified;

    WatchFlow(boolean returningAccount) { screen = returningAccount ? Screen.CHECKING : Screen.SIGN_IN; }
    Screen screen() { return screen; }
    Auth auth() { return auth; }
    boolean signedIn(long now) { return verified && verifiedUntil > now; }
    long expiresAt() { return verifiedUntil; }

    void account(Auth next, long expiry, long now) {
        auth = next;
        switch (next) {
            case SIGNED_IN -> {
                if (expiry <= now) { signIn(); return; }
                verified = true; verifiedUntil = expiry;
                if (screen != Screen.BROWSER) screen = Screen.ORB;
            }
            case SIGNED_OUT -> signIn();
            case VERIFICATION -> { verified = false; verifiedUntil = 0; screen = Screen.SIGN_IN; }
            case UNAVAILABLE -> {
                if (!signedIn(now) && screen != Screen.SIGN_IN) screen = Screen.ERROR;
            }
            case CHECKING -> { /* Keep an in-progress sign-in visible. */ }
        }
    }
    void signIn() { verified = false; verifiedUntil = 0; auth = Auth.SIGNED_OUT; screen = Screen.SIGN_IN; }
    void authNavigation() { verified = false; verifiedUntil = 0; auth = Auth.CHECKING; screen = Screen.SIGN_IN; }
    void openBrowser(long now) { screen = signedIn(now) ? Screen.BROWSER : Screen.SIGN_IN; }
    void returnToOrb(long now) { screen = signedIn(now) ? Screen.ORB : Screen.SIGN_IN; }
    void checking(boolean returningAccount) {
        verified = false; verifiedUntil = 0; auth = Auth.CHECKING;
        screen = returningAccount ? Screen.CHECKING : Screen.SIGN_IN;
    }
    boolean expire(long now) {
        if (verified && verifiedUntil <= now) { signIn(); return true; }
        return false;
    }
    void failure() { screen = Screen.ERROR; }
}
