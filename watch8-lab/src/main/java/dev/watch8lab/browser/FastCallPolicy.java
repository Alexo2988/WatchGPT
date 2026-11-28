package dev.watch8lab.browser;

/** Pure decision for preserving an already loaded or loading exact personal Dot. */
final class FastCallPolicy {
    static boolean reuse(boolean opening,boolean session,boolean intendedTarget,
                         boolean onTarget,boolean unresolvedLocation,boolean loaded){
        if(!intendedTarget)return false;
        if(opening)return true;
        return session&&(onTarget||(!loaded&&unresolvedLocation));
    }
    private FastCallPolicy(){}
}
