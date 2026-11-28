package dev.watch8lab.browser;

/** Pure decision for preserving an already loaded or loading exact personal Dot. */
final class FastCallPolicy {
    static boolean reuse(boolean opening,boolean session,boolean intendedTarget,
                         boolean onTarget,boolean unresolvedLocation,boolean loaded){
        if(session&&onTarget)return true;
        if(!intendedTarget)return false;
        return opening||(session&&!loaded&&unresolvedLocation);
    }
    private FastCallPolicy(){}
}
