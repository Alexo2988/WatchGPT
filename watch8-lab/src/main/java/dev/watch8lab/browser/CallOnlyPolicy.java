package dev.watch8lab.browser;
final class CallOnlyPolicy {
    static boolean filter(boolean enabled,boolean browserVisible,boolean setup,boolean exactDot){
        return enabled&&!browserVisible&&!setup&&exactDot;
    }
    static boolean reuse(boolean opening,boolean session,boolean intendedTarget,boolean onTarget,boolean unresolved,boolean loaded){
        if(session&&onTarget)return true;
        return intendedTarget&&(opening||(session&&unresolved&&!loaded));
    }
    private CallOnlyPolicy(){}
}
