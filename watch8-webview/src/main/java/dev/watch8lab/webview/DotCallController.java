package dev.watch8lab.webview;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.MutableContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Explicitly initiated calls in a system WebView. No external browser automation. */
final class DotCallController {
    private static final String DOTS="https://chatgpt.com/dots",LOGIN="https://chatgpt.com/auth/login";
    private static DotCallController instance;
    interface Ui {
        FrameLayout browserHolder();
        void display(String phase,String text,String detail,boolean browser,boolean busy,boolean ending);
        void requestStart(boolean manual);
    }
    static DotCallController get(Context c){
        if(instance==null)instance=new DotCallController(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final String fixed,bridge;
    private MutableContextWrapper webContext;
    private WebView web;
    private Ui ui;
    private DotCallService service;
    private String dot,current="",phase="IDLE",text="",detail="";
    private boolean resumed,showWeb,setup,authSeen,redirected,loaded,ready,openControl;
    private boolean pending,manual,armed,requested,ending,sawOpen,inspectInFlight;
    private long serial,token,callStartedAt;
    private int generation,pageEpoch,missingEnd,lastSeconds=-1;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(web==null)return;
            if(ui!=null||busy())inspect("inspect");
            handler.postDelayed(this,1000);
        }
    };
    private DotCallController(Context c){
        app=c;prefs=app.getSharedPreferences("dots",Context.MODE_PRIVATE);
        fixed=OriginPolicy.dotUrl(read("personal-dot.txt",1024).trim());
        dot=fixed.isEmpty()?OriginPolicy.dotUrl(prefs.getString("dot","")):fixed;
        bridge=read("dot-controls.js",65536);
        text=idleText();
    }
    private String read(String path,int max){
        try(InputStream in=app.getAssets().open(path)){return new String(in.readNBytes(max),StandardCharsets.UTF_8);}
        catch(Exception e){return "";}
    }
    String dotLink(){return dot;}
    boolean fixedLink(){return !fixed.isEmpty();}
    String currentDot(){return OriginPolicy.dotUrl(current);}
    boolean busy(){return token!=0;}
    boolean browserVisible(){return showWeb;}
    long activeToken(){return token;}
    long callStartedAt(){return callStartedAt;}
    String callText(){return text;}
    boolean matches(long id){return id!=0&&token==id;}
    private String idleText(){return dot.isEmpty()?"Dot einrichten":"Bereit";}
    private String target(){return dot.isEmpty()?DOTS:dot;}
    private boolean micGranted(){return app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private boolean targetReady(){return OriginPolicy.sameDot(current,dot)&&web!=null&&OriginPolicy.sameDot(web.getUrl(),dot);}
    String providerInfo(){
        try{
            PackageInfo p=WebView.getCurrentWebViewPackage();
            if(p==null)return "Kein nutzbarer System-WebView-Provider erkannt. Samsung Internet allein reicht nicht aus.";
            return "Provider: "+p.packageName+"\nVersion: "+p.versionName+"\nInitialisierung und Dot-Audio müssen praktisch funktionieren.";
        }catch(RuntimeException|LinkageError e){return "System-WebView nicht verfügbar ("+e.getClass().getSimpleName()+")";}
    }
    boolean checkProvider(){
        try{if(WebView.getCurrentWebViewPackage()!=null)return true;}
        catch(RuntimeException|LinkageError ignored){}
        if(!busy()){showWeb=false;state("ERROR","Keine System-WebView · ⋮");report(providerInfo());}
        return false;
    }
    void attach(Ui owner){
        if(ui!=null&&ui!=owner)unparent();
        ui=owner;
        if(web!=null){reparent();if(!busy())web.onResume();}
        publish();
    }
    private void reparent(){
        if(web==null||ui==null)return;
        FrameLayout holder=ui.browserHolder();
        if(webContext!=null)webContext.setBaseContext(holder.getContext());
        if(web.getParent()!=holder){unparent();holder.addView(web,new FrameLayout.LayoutParams(-1,-1));}
    }
    private void unparent(){
        if(web!=null&&web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);
    }
    void setResumed(Ui owner,boolean value){if(ui==owner){resumed=value;if(value)tryStart();}}
    void detach(Ui owner){
        if(ui!=owner)return;
        resumed=false;ui=null;
        if(pending&&!requested){finish("IDLE",idleText());return;}
        unparent();
        if(webContext!=null)webContext.setBaseContext(app);
        if(web!=null&&!busy())web.onPause();
        // Keep the WebView, timer polling and service alive during a user-started call.
    }
    private void publish(){
        if(ui!=null)ui.display(phase,text,detail,showWeb,busy(),ending);
        if(service!=null&&busy())service.refresh(token,text,callStartedAt);
    }
    private void state(String p,String t){phase=p;text=t;publish();}
    private void report(String s){detail=s;publish();}
    void permissionDenied(String why){if(!busy())state("ERROR",why);}
    void showOrb(){showWeb=false;publish();}
    void showBrowser(){
        if(ui==null||!checkProvider())return;
        showWeb=true;
        if(web==null){if(!open(target()))return;}
        publish();
    }
    void login(){
        if(busy()||ui==null||!checkProvider())return;
        closeWeb();setup=true;authSeen=true;redirected=false;showWeb=true;
        state("IDLE","Bitte anmelden");open(LOGIN);
    }
    void chooseDot(){
        if(busy()||ui==null||!checkProvider())return;
        closeWeb();setup=true;authSeen=false;redirected=false;showWeb=true;
        state("IDLE","Dot auswählen");open(target());
    }
    boolean saveDot(String raw){
        if(busy()||fixedLink())return false;
        String valid=OriginPolicy.dotUrl(raw);if(valid.isEmpty())return false;
        closeWeb();dot=valid;prefs.edit().putString("dot",valid).apply();
        setup=false;authSeen=false;redirected=false;showWeb=false;state("IDLE",idleText());return true;
    }
    void backFromWeb(){
        if(!busy()){closeWeb();setup=false;authSeen=false;redirected=false;state("IDLE",idleText());}
        showOrb();
    }
    void startCall(boolean manualStart){
        if(ui==null||!resumed||busy()||!checkProvider())return;
        if(dot.isEmpty()){login();return;}
        if(!micGranted()||!DotCallService.canNotify(app)){state("ERROR","Mikrofon und Meldungen erlauben");return;}
        if(manualStart&&!targetReady()){state("ERROR","Dot im Browser öffnen");return;}
        if(!targetReady())closeWeb();
        setup=false;authSeen=false;redirected=false;showWeb=manualStart;
        serial=Math.max(serial+1,SystemClock.elapsedRealtime());token=serial;
        pending=true;manual=manualStart;armed=false;requested=false;ending=false;sawOpen=false;
        callStartedAt=0;missingEnd=0;lastSeconds=-1;
        state("CONNECTING","Dot wird angerufen …");long id=token;
        try{app.startForegroundService(new Intent(app,DotCallService.class).setAction(DotCallService.START).putExtra(DotCallService.TOKEN,id));}
        catch(RuntimeException e){abort("Anrufdienst konnte nicht starten");return;}
        if(web==null&&!open(target()))return;
        tryStart();
        handler.postDelayed(()->{if(matches(id)&&pending)abort("Anruftaste nicht gefunden · ⋮");},45000);
    }
    void serviceReady(DotCallService s,long id){if(matches(id)){service=s;publish();tryStart();}}
    void serviceFailed(long id){if(matches(id))abort("Anrufdienst nicht verfügbar");}
    void serviceDestroyed(DotCallService owner,long id){
        if(service==owner)service=null;
        if(matches(id))finish("ERROR","Anrufdienst beendet");
    }
    private void tryStart(){
        if(!busy()||!resumed||ui==null||service==null||!pending||ending||!targetReady()||!micGranted())return;
        if(!manual&&!ready)return;
        pending=false;armed=true;requested=!manual;
        long id=token;
        if(manual){showWeb=true;state("CONNECTING","Im Browser anrufen");}
        else {showWeb=false;state("CONNECTING","Dot wird angerufen …");inspect("dotStart");}
        handler.postDelayed(()->{if(matches(id)&&!sawOpen&&!ending)abort("Anruf nicht bestätigt · ⋮");},manual?90000:45000);
    }
    void hangUp(long id){if(matches(id))hangUp();}
    void hangUp(){
        if(!busy()||ending)return;
        if(requested&&targetReady()){
            ending=true;pending=false;state("CONNECTING","Anruf wird beendet …");inspect("dotEnd");
            long id=token;handler.postDelayed(()->{if(matches(id)&&ending)finish("IDLE",idleText());},1800);
        }else finish("IDLE",idleText());
    }
    private void abort(String why){finish("ERROR",why);}
    private void clearCall(){
        boolean had=busy();token=0;service=null;pending=false;manual=false;armed=false;requested=false;ending=false;sawOpen=false;missingEnd=0;lastSeconds=-1;callStartedAt=0;
        if(had)app.stopService(new Intent(app,DotCallService.class));
    }
    private void finish(String p,String message){
        clearCall();closeWeb();setup=false;authSeen=false;redirected=false;showWeb=false;state(p,message);report(p.equals("ERROR")?message:"Anruf beendet");
    }
    private void closeWeb(){
        generation++;pageEpoch++;loaded=false;ready=false;openControl=false;inspectInFlight=false;current="";
        handler.removeCallbacks(tick);
        WebView old=web;
        if(old!=null){
            unparent();web=null;webContext=null;
            try{old.stopLoading();old.setWebChromeClient(null);old.setWebViewClient(new WebViewClient());old.destroy();}catch(RuntimeException ignored){}
            try{CookieManager.getInstance().flush();}catch(RuntimeException ignored){}
        }
    }
    private void needLogin(){
        boolean hadCapture=armed;
        clearCall();setup=true;authSeen=true;showWeb=true;
        if(hadCapture||ui==null){closeWeb();if(ui!=null)open(LOGIN);}
        state("IDLE","Bitte anmelden");report("Nach Anmeldung erneut Anruf drücken");
    }
    private boolean open(String url){
        if(web!=null)return true;
        if(ui==null||!OriginPolicy.navigation(url)||!checkProvider())return false;
        if(bridge.isEmpty()){abort("Anrufsteuerung fehlt");return false;}
        try{
            new StartupRecovery(app).stage("webview-init");
            webContext=new MutableContextWrapper(ui.browserHolder().getContext());
            WebView created=new WebView(webContext);web=created;generation++;pageEpoch++;
            WebSettings settings=created.getSettings();
            settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setMediaPlaybackRequiresUserGesture(false);settings.setSafeBrowsingEnabled(true);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSupportMultipleWindows(false);
            CookieManager cookies=CookieManager.getInstance();cookies.setAcceptCookie(true);
            cookies.setAcceptThirdPartyCookies(created,false);
            created.setWebViewClient(client);created.setWebChromeClient(chrome);
            reparent();created.onResume();current=url;created.loadUrl(url);
            handler.removeCallbacks(tick);handler.postDelayed(tick,1000);
            new StartupRecovery(app).stage("webview-loaded");return true;
        }catch(RuntimeException|LinkageError failure){
            abort("WebView-Start fehlgeschlagen · ⋮");report(failure.getClass().getSimpleName());return false;
        }
    }
    private void location(WebView source,String url){
        if(source!=web)return;
        current=url==null?"":url;
        if(!OriginPolicy.navigation(current)){source.stopLoading();abort("Navigation blockiert");return;}
        if(!OriginPolicy.chatPage(current)){
            if(!setup||busy())needLogin();
            else {authSeen=true;showWeb=true;publish();}
            return;
        }
        if(busy()&&armed&&!targetReady()){abort("Dot-Seite gewechselt");return;}
        if(setup&&authSeen&&!redirected&&!dot.isEmpty()&&!targetReady()){
            redirected=true;
            handler.post(()->{if(source==web&&setup&&!targetReady()&&OriginPolicy.chatPage(current))source.loadUrl(dot);});
        }
    }
    private final WebViewClient client=new WebViewClient(){
        @Override public boolean shouldOverrideUrlLoading(WebView source,WebResourceRequest r){
            if(!r.isForMainFrame())return false;
            if(source!=web)return true;
            if(!OriginPolicy.navigation(r.getUrl().toString())){report("Navigation blockiert");return true;}
            return false;
        }
        @Override public void onPageStarted(WebView source,String url,android.graphics.Bitmap icon){
            if(source!=web)return;pageEpoch++;loaded=false;ready=false;openControl=false;inspectInFlight=false;current=url;report("Lade Seite");location(source,url);
        }
        @Override public void doUpdateVisitedHistory(WebView source,String url,boolean reload){
            if(source==web){if(!java.util.Objects.equals(current,url)){pageEpoch++;ready=false;inspectInFlight=false;}location(source,url);}
        }
        @Override public void onPageFinished(WebView source,String url){
            if(source!=web)return;loaded=true;location(source,url);
            if(source==web){try{CookieManager.getInstance().flush();}catch(RuntimeException ignored){}inspect("inspect");}
        }
        @Override public void onReceivedError(WebView source,WebResourceRequest r,WebResourceError error){
            if(source==web&&r.isForMainFrame())abort("Seite nicht erreichbar · ⋮");
        }
        @Override public boolean onRenderProcessGone(WebView source,RenderProcessGoneDetail d){
            if(source==web)abort("WebView-Prozess beendet · ⋮");return true;
        }
    };
    private final WebChromeClient chrome=new WebChromeClient(){
        @Override public void onPermissionRequest(PermissionRequest r){
            boolean allowed=targetReady()&&CallAccess.mayCapture(busy(),service!=null,armed,ending,micGranted())
                &&r.getOrigin()!=null&&"chatgpt.com".equals(OriginPolicy.host(r.getOrigin().toString()));
            String[] resources=r.getResources();
            if(!allowed||resources==null||resources.length!=1||!PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resources[0])){r.deny();return;}
            r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});report("Mikrofon freigegeben");
        }
    };
    private void inspect(String action){
        WebView source=web;
        if(source==null||!loaded||!OriginPolicy.chatPage(current)||!OriginPolicy.chatPage(source.getUrl()))return;
        boolean command=!"inspect".equals(action);
        if(!command&&inspectInFlight)return;
        if(command&&(!busy()||!targetReady()))return;
        int g=generation,p=pageEpoch;
        String path=dot.isEmpty()?"":URI.create(dot).getRawPath();
        String js=bridge+"("+JSONObject.quote(action)+","+JSONObject.quote(path)+")";
        if(!command)inspectInFlight=true;
        try{
            source.evaluateJavascript(js,result->{
                if(source!=web||g!=generation||p!=pageEpoch)return;
                if(!command)inspectInFlight=false;
                try{
                    Object parsed=new JSONTokener(result).nextValue();
                    if(parsed instanceof JSONObject)accept((JSONObject)parsed);
                    else if(parsed instanceof String){Object inner=new JSONTokener((String)parsed).nextValue();if(inner instanceof JSONObject)accept((JSONObject)inner);}
                }catch(Exception ignored){}
            });
        }catch(RuntimeException e){inspectInFlight=false;if(command)abort("Anrufsteuerung fehlgeschlagen");}
    }
    private void accept(JSONObject m){
        if(!"snapshot".equals(m.optString("kind")))return;
        String selected=OriginPolicy.dotUrl(current);
        if(setup&&dot.isEmpty()&&!fixedLink()&&!selected.isEmpty()&&m.optBoolean("dotReady")&&!m.optBoolean("login")){
            dot=selected;prefs.edit().putString("dot",dot).apply();
        }
        ready=targetReady()&&m.optBoolean("dotReady");openControl=targetReady()&&m.optBoolean("dotOpen");
        if(m.optBoolean("login")&&!ready&&!openControl&&!armed){if(!setup||busy())needLogin();return;}
        if(setup&&ready){setup=false;authSeen=false;redirected=false;showWeb=false;state("IDLE",idleText());report("Dot bereit");}
        if(ending){if(ready&&!openControl)finish("IDLE",idleText());return;}
        tryStart();
        if(!busy()||!armed){if(ready)report("Dot-Anruftaste erkannt");return;}
        String result=m.optString("result");
        if("CONTROL_MISSING".equals(result)||"WRONG_PAGE".equals(result)){abort("Anruftaste nicht erkannt · ⋮");return;}
        if(openControl){
            sawOpen=true;requested=true;missingEnd=0;
            if(callStartedAt==0)callStartedAt=System.currentTimeMillis();
            if(manual){manual=false;showWeb=false;}
            int seconds=m.optInt("timerSeconds",-1);
            if(seconds>=0&&lastSeconds>=0&&seconds>lastSeconds&&seconds-lastSeconds<=10)state("CONNECTED","Anruf läuft");
            else if(!"CONNECTED".equals(phase))state("CONNECTING","Anruf geöffnet …");
            lastSeconds=seconds;
            report("Anruf-Oberfläche erkannt; Audio unbestätigt");
        }else if(sawOpen&&ready&&++missingEnd>=2){finish("IDLE",idleText());}
    }
}
