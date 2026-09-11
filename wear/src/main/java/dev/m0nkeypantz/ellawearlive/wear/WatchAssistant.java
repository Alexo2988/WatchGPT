package dev.m0nkeypantz.ellawearlive.wear;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Intent;
import android.provider.Settings;

/** Opens system-owned assistant selection; never silently changes the watch's default. */
final class WatchAssistant {
    static boolean available(Activity activity) {
        RoleManager roles = activity.getSystemService(RoleManager.class);
        return roles != null && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT);
    }
    static boolean selected(Activity activity) {
        RoleManager roles = activity.getSystemService(RoleManager.class);
        return roles != null && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && roles.isRoleHeld(RoleManager.ROLE_ASSISTANT);
    }
    static String description(Activity activity) {
        return selected(activity) ? "WatchGPT is your default assistant" : available(activity) ? "Choose WatchGPT for the assistant shortcut" : "Choose WatchGPT in your watch's default apps or button settings";
    }
    static boolean choose(Activity activity, int requestCode) {
        // ASSISTANT is available but not requestable through RequestRoleActivity on AOSP/Wear OS.
        // Its system-owned management screen is the supported selection route.
        for (String action : new String[]{Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS}) {
            try { activity.startActivityForResult(new Intent(action), requestCode); return true; }
            catch (RuntimeException unsupported) { }
        }
        return false;
    }
    private WatchAssistant() { }
}
