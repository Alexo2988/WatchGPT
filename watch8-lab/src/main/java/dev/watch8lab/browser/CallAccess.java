package dev.watch8lab.browser;

/** Runtime permission alone is insufficient: a user-started, promoted service owns capture. */
final class CallAccess {
    static boolean mayCapture(boolean active,boolean service,boolean armed,boolean ending,boolean permission){
        return active&&service&&armed&&!ending&&permission;
    }
    private CallAccess(){}
}
