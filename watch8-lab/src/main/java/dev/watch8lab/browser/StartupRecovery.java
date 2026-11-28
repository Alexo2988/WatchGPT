package dev.watch8lab.browser;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.List;

/** Local, redacted startup checkpoints; never export crash traces or account data. */
final class StartupRecovery {
    private final Context app;
    private final SharedPreferences prefs;
    StartupRecovery(Context c){app=c.getApplicationContext();prefs=app.getSharedPreferences("startup_recovery",Context.MODE_PRIVATE);}
    void stage(String stage){prefs.edit().putString("stage",stage).apply();}
    String previousCrash(){
        if(Build.VERSION.SDK_INT<30)return "";
        try{
            ActivityManager am=app.getSystemService(ActivityManager.class);
            if(am==null)return "";
            List<ApplicationExitInfo> exits=am.getHistoricalProcessExitReasons(app.getPackageName(),0,12);
            long seen=prefs.getLong("lastSeenCrash",0);
            long cutoff=System.currentTimeMillis()-24L*60*60*1000;
            for(ApplicationExitInfo exit:exits){
                if(exit.getTimestamp()<=seen||exit.getTimestamp()<cutoff)continue;
                if(!app.getPackageName().equals(exit.getProcessName()))continue;
                int reason=exit.getReason();
                if(reason!=ApplicationExitInfo.REASON_CRASH&&reason!=ApplicationExitInfo.REASON_CRASH_NATIVE&&reason!=ApplicationExitInfo.REASON_ANR)continue;
                String stage=prefs.getString("stage","vorherige Version");
                String description=(reason==ApplicationExitInfo.REASON_CRASH_NATIVE?"Nativer Absturz":reason==ApplicationExitInfo.REASON_ANR?"App reagierte nicht":"Java-Absturz")+" · "+stage;
                prefs.edit().putLong("lastSeenCrash",exit.getTimestamp()).putString("lastCrash",description).apply();
                return description;
            }
        }catch(RuntimeException ignored){}
        return "";
    }
    String summary(String fresh){
        String last=fresh.isEmpty()?prefs.getString("lastCrash","Kein gespeicherter Absturz"):fresh;
        return "Watch Gecko Fast 0.8.0\nAndroid "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT+"\nABI "+(Build.SUPPORTED_ABIS.length>0?Build.SUPPORTED_ABIS[0]:"unbekannt")+"\nLetzter Fehler: "+last+"\nLetzter Startschritt: "+prefs.getString("stage","unbekannt");
    }
}
