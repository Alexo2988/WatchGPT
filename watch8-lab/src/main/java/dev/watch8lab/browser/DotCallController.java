package dev.watch8lab.browser;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.net.URI;
import java.util.List;
import org.json.JSONObject;
import org.mozilla.geckoview.*;

/**
 * Process-scoped controller, retained by the running call service.
 * No Activity or GeckoView is retained after detach. All mutations run on main.
 */
final class DotCallController {
    static final String DOTS="https://chatgpt.com/dots", LOGIN="https://chatgpt.com/auth/login";
    private static final String EXT="watch8-lab-voice@local", TAG="DotLab";
    private static DotCallController instance;
    interface Ui {
        void display(String phase,String text,String detail,boolean browser,boolean busy,boolean ending,boolean autoCall);
        void requestStart(boolean manual);
        GeckoView browserView();
    }

    static DotCallController get(Context c){
        if(instance==null)instance=new DotCallController(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private GeckoRuntime runtime;
    private WebExtension installedExtension;
    private WebExtension.Port filterPort;
    private boolean lean,filterWaiting,filterActive;
    private int blockedImages,blockedFonts,filterRevision;
    private String previousTrace="";
    private final CallOnlyTrace trace=new CallOnlyTrace();
    private long missingSince;
    private final Runnable expireWarm=this::expireWarmSession;
    private void expireWarmSession(){
        if(!busy()&&!showWeb&&!setup){closeSession();state("IDLE",idleText());}
    }
    private GeckoSession session;
    private GeckoView view;
    private Ui ui;
    private WebExtension.Port port;
    private DotCallService service;
    private boolean resumed,opening,desktop,compact,showWeb,setup,authSeen,redirected,resumeAfterLogin,deferredStart;
    private boolean pending,manual,armed,requested,ending,sawOpen,ready,openControl,loaded;
    private int generation,blanks,missingEnd;
    private long serial,token,snapshotAt,callStartedAt;
    private String dot, destination=DOTS,current="",phase="IDLE",text="",detail="";
    private boolean autoCall;

    private DotCallController(Context c){
        app=c;
        // Same private preference file as previous BrowserActivity.getPreferences().
        String name=BrowserActivity.class.getName();
        String prefix=app.getPackageName()+".";
        // Activity.getPreferences() uses its local class name, which can be fully qualified
        // when applicationId differs from the Java namespace.
        String localName=name.startsWith(prefix)?name.substring(prefix.length()):name;
        prefs=app.getSharedPreferences(localName,Context.MODE_PRIVATE);
        SharedPreferences previous=app.getSharedPreferences("BrowserActivity",Context.MODE_PRIVATE);
        if(!prefs.contains("personalDotLink")&&previous.contains("personalDotLink")){
            prefs.edit().putString("personalDotLink",previous.getString("personalDotLink",""))
                .putBoolean("autoCall",previous.getBoolean("autoCall",true))
                .putBoolean("desktop",previous.getBoolean("desktop",true))
                .putBoolean("compact",previous.getBoolean("compact",true)).apply();
        }
        dot=OriginPolicy.dotUrl(prefs.getString("personalDotLink",""));
        autoCall=prefs.getBoolean("autoCall",true);
        lean=prefs.getBoolean("callOnly",true);
        desktop=prefs.getBoolean("desktop",true);
        compact=prefs.getBoolean("compact",true);
        destination=dotDestination();text=idleText();
    }

    String dotLink(){return dot;}
    String currentDot(){return OriginPolicy.dotUrl(current);}
    boolean busy(){return token!=0;}
    boolean autoCall(){return autoCall;}
    boolean callOnly(){return lean;}
    String timingSummary(){return previousTrace.isEmpty()||busy()?currentTrace():previousTrace+"\n\nAktuell:\n"+currentTrace();}
    private String currentTrace(){return trace.summary()+"\nFilter: "+(filterActive?"aktiv":lean?"nicht aktiv":"Vollmodus")+"\nBilder blockiert: "+blockedImages+"\nSchriften blockiert: "+blockedFonts;}
    boolean browserVisible(){return showWeb;}
    long activeToken(){return token;}
    long callStartedAt(){return callStartedAt;}
    String callText(){return text;}
    boolean matches(long id){return id!=0&&token==id;}
    private String dotDestination(){return dot.isEmpty()?DOTS:dot;}
    private String idleText(){return dot.isEmpty()?"Dot einrichten":"Bereit";}
    private boolean targetReady(){return OriginPolicy.sameDot(current,dot);}
    private boolean micGranted(){return app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private boolean visible(){return ui!=null;}
    void markEntry(){if(!busy()&&session==null&&!opening)trace.begin(SystemClock.elapsedRealtime());}
    private void mark(String name){trace.mark(name,SystemClock.elapsedRealtime());}
    private boolean freshReady(){return targetReady()&&ready&&port!=null&&SystemClock.elapsedRealtime()-snapshotAt<5000;}
    private boolean reusable(){
        return CallOnlyPolicy.reuse(opening,session!=null,OriginPolicy.sameDot(destination,dot),targetReady(),
                current.isEmpty()||"about:blank".equals(current),loaded);
    }
    void prepare(){
        if(!visible()||!resumed||busy()||setup||showWeb||dot.isEmpty())return;
        handler.removeCallbacks(expireWarm);
        if(!reusable()){
            closeSession();destination=dotDestination();trace.ensure(SystemClock.elapsedRealtime());
            state("WARMING","Dot wird geladen …");openSession();
        }else if(freshReady())state("READY","Dot bereit");
        else {state("WARMING","Dot wird geladen …");send("inspect");}
        if(session!=null||opening)handler.postDelayed(expireWarm,120000);
    }
    void toggleCallOnly(){
        if(busy())return;
        lean=!lean;prefs.edit().putBoolean("callOnly",lean).apply();
        closeSession();destination=dotDestination();showWeb=false;setup=false;
        trace.begin(SystemClock.elapsedRealtime());
        state("IDLE",lean?"Call-Only aktiv":"Vollmodus aktiv");
        prepare();
    }
    private void filterConfig(boolean enabled){
        if(filterPort==null)return;
        try{
            JSONObject config=new JSONObject().put("kind","configure").put("revision",filterRevision)
                .put("enabled",enabled).put("dotPath",enabled&&!dot.isEmpty()?URI.create(dot).getRawPath():"");
            filterPort.postMessage(config);
        }catch(Exception ignored){}
    }
    private void disableFilter(){
        filterWaiting=false;filterActive=false;filterRevision++;filterConfig(false);
    }
    private void connectFilter(WebExtension ext){
        ext.setMessageDelegate(new WebExtension.MessageDelegate(){
            @Override public void onConnect(WebExtension.Port connected){
                if(connected.sender.session!=null){connected.disconnect();return;}
                filterPort=connected;
                connected.setDelegate(new WebExtension.PortDelegate(){
                    @Override public void onPortMessage(Object msg,WebExtension.Port source){
                        if(source!=filterPort||!(msg instanceof JSONObject))return;
                        JSONObject data=(JSONObject)msg;
                        String kind=data.optString("kind");
                        if(data.optInt("revision",-1)!=filterRevision)return;
                        if("configured".equals(kind)&&filterWaiting){
                            filterActive=data.optBoolean("enabled")&&data.optBoolean("registered");
                            mark("Filter");continueLoad(generation);
                        }else if("counts".equals(kind)){
                            blockedImages=Math.max(0,data.optInt("images"));
                            blockedFonts=Math.max(0,data.optInt("fonts"));
                        }
                    }
                    @Override public void onDisconnect(WebExtension.Port source){
                        if(source==filterPort){filterPort=null;filterActive=false;}
                    }
                });
                filterConfig(filterWaiting);
            }
        },"watch8CallOnly");
    }
    private void loadPrepared(){
        if(session==null)return;
        filterActive=false;blockedImages=0;blockedFonts=0;filterRevision++;
        if(!CallOnlyPolicy.filter(lean,showWeb,setup,OriginPolicy.sameDot(destination,dot))){
            filterWaiting=false;filterConfig(false);continueLoad(generation);return;
        }
        // Wait at most 650ms for activation. If absent or failed, load the unfiltered page.
        filterWaiting=true;final int attempt=generation;filterConfig(true);
        handler.postDelayed(()->{
            if(attempt==generation&&filterWaiting){
                disableFilter();continueLoad(attempt);
            }
        },650);
    }
    private void continueLoad(int attempt){
        if(attempt!=generation||session==null||!opening)return;
        filterWaiting=false;opening=false;mark("Navigation");
        try{session.loadUri(destination);new StartupRecovery(app).stage("gecko-loaded");}
        catch(RuntimeException|LinkageError e){abort("Browserstart fehlgeschlagen · ⋮");}
    }

    void attach(Ui owner,GeckoView gecko){
        if(view!=null&&view!=gecko)releaseView();
        ui=owner;view=gecko;handler.removeCallbacks(expireWarm);
        if(session!=null){
            try{if(view==null)view=owner.browserView();view.setSession(session);session.setActive(true);session.setFocused(true);send("inspect");}
            catch(RuntimeException|LinkageError failure){abort("Browser-Oberfläche konnte nicht starten");}
        }else if(showWeb&&!opening)openSession();
        publish();
    }
    void setResumed(Ui owner,boolean value){
        if(ui!=owner)return;
        resumed=value;
        if(value){tryStart();consumeDeferred();}
    }
    void detach(Ui owner){
        if(ui!=owner)return;
        resumed=false;ui=null;
        releaseView();
        if(session!=null){
            session.setFocused(false);
            // GeckoView releases its display on detach. The call owns the session.
            session.setActive(busy());
            if(busy()){
                GeckoSession keep=session;long id=token;
                handler.postDelayed(()->{if(ui==null&&session==keep&&matches(id))keep.setActive(true);},150);
            }
        }
        if(!busy()&&opening)closeSession();
        if(!busy()&&!showWeb&&!setup&&session!=null){snapshotAt=0;ready=false;handler.removeCallbacks(expireWarm);handler.postDelayed(expireWarm,30000);}
    }
    private void releaseView(){
        GeckoView old=view;view=null;
        if(old!=null&&old.getSession()!=null)try{old.releaseSession();}catch(RuntimeException ignored){}
    }
    private void publish(){
        if(ui!=null)ui.display(phase,text,detail,showWeb,busy(),ending,autoCall);
        if(service!=null&&busy())service.refresh(token,text,callStartedAt);
    }
    private void state(String p,String t){phase=p;text=t;publish();}
    private void report(String s){
        String next=(desktop?(compact?"Desktop kompakt":"Desktop breit"):"Mobil")+(armed?" · Mic an":" · Mic aus")+"\n"+s;
        if(!next.equals(detail)){detail=next;Log.i(TAG,s);publish();}
    }
    void toggleAutoCall(){autoCall=!autoCall;prefs.edit().putBoolean("autoCall",autoCall).apply();publish();}
    void launch(boolean call){
        if(busy()){showOrb();return;}
        if(dot.isEmpty()){login(call);return;}
        if(call&&ui!=null)ui.requestStart(false);
        else prepare();
    }
    void showOrb(){showWeb=false;publish();}
    void showBrowser(){
        showWeb=true;
        if(!busy()&&(filterActive||filterWaiting)){closeSession();destination=dotDestination();}
        if(session==null&&!opening){destination=dotDestination();openSession();}
        publish();
    }
    void login(boolean resume){
        if(busy()||!visible())return;
        closeSession();setup=true;authSeen=true;redirected=false;resumeAfterLogin=resume;deferredStart=false;
        destination=LOGIN;showWeb=true;state("IDLE","Bitte anmelden");openSession();
    }
    void chooseDot(){
        if(busy()||!visible())return;
        closeSession();setup=true;authSeen=false;redirected=false;resumeAfterLogin=autoCall;
        destination=DOTS;showWeb=true;state("IDLE","Dot auswählen");openSession();
    }
    private void remember(String url){dot=url;prefs.edit().putString("personalDotLink",url).apply();}
    boolean saveDot(String raw){
        if(busy())return false;
        String valid=OriginPolicy.dotUrl(raw);if(valid.isEmpty())return false;
        closeSession();remember(valid);setup=false;authSeen=false;redirected=false;resumeAfterLogin=false;deferredStart=false;
        destination=dotDestination();showWeb=false;state("IDLE",idleText());report("Dot-Link lokal gespeichert");
        if(autoCall&&ui!=null&&resumed)ui.requestStart(false);
        else prepare();
        return true;
    }
    void browserMode(boolean d,boolean c){
        if(busy())return;
        closeSession();desktop=d;compact=c;
        prefs.edit().putBoolean("desktop",d).putBoolean("compact",c).apply();
        destination=dotDestination();showWeb=true;openSession();publish();
    }
    void backFromWeb(){
        if(busy()){showOrb();return;}
        setup=false;resumeAfterLogin=false;deferredStart=false;authSeen=false;redirected=false;
        showWeb=false;state("IDLE",idleText());prepare();
    }
    void permissionDenied(String why){if(!busy())state("ERROR",why);}

    // Called only by a resumed Activity after permission and notification checks.
    void startCall(boolean manualStart){
        if(!visible()||!resumed||busy())return;
        if(dot.isEmpty()){login(true);return;}
        if(!micGranted()||!DotCallService.canNotify(app)){state("ERROR","Mikrofon und Benachrichtigungen erlauben");return;}
        if(manualStart&&!targetReady()){state("ERROR","Persönlichen Dot im Browser öffnen");return;}
        boolean reuse=reusable();
        if(!reuse){closeSession();destination=dotDestination();}
        else if(targetReady())destination=dotDestination();
        handler.removeCallbacks(expireWarm);
        trace.call(SystemClock.elapsedRealtime(),reuse?(freshReady()?"bereit":"lädt"):"kalt");
        if(freshReady())mark("Anruftaste");
        setup=false;resumeAfterLogin=false;deferredStart=false;showWeb=manualStart;
        serial=Math.max(serial+1,SystemClock.elapsedRealtime());
        token=serial;pending=true;manual=manualStart;armed=false;requested=false;ending=false;sawOpen=false;
        callStartedAt=0;missingEnd=0;missingSince=0;
        state("CONNECTING",manual?"Anruf vorbereiten …":freshReady()?"Dot wird angerufen …":"Browser / Dot startet …");
        final long id=token;
        try{app.startForegroundService(new Intent(app,DotCallService.class).setAction(DotCallService.START).putExtra(DotCallService.TOKEN,id));}
        catch(RuntimeException e){abort("Anrufdienst konnte nicht starten");return;}
        if(session==null&&!opening)openSession();else if(!opening)send("inspect");
        handler.postDelayed(()->{if(matches(id)&&pending)abort("Anruftaste nicht gefunden · ⋮");},45000);
    }
    void serviceReady(DotCallService owner,long id){
        if(!matches(id))return;
        service=owner;mark("Dienst");publish();tryStart();
        if(pending&&!manual)send("inspect");
    }
    void serviceFailed(long id){if(matches(id))abort("Anrufdienst nicht verfügbar");}
    void serviceDestroyed(DotCallService owner,long id){
        if(service==owner)service=null;
        if(matches(id))finish("ERROR","Anrufdienst beendet");
    }
    private void tryStart(){
        if(!busy()||service==null||!pending||ending||!targetReady()||!micGranted())return;
        if(!manual&&!freshReady())return;
        pending=false;armed=true;requested=!manual;
        if(session!=null){session.setActive(true);session.setFocused(visible());}
        long id=token;
        if(manual){state("CONNECTING","Anruf im Browser starten");report("Mikrofon für Dot freigegeben");}
        else {mark("Anrufbefehl");state("CONNECTING","Dot wird angerufen …");send("dotStart");}
        handler.postDelayed(()->{if(matches(id)&&!sawOpen&&!ending)abort("Anruf nicht bestätigt · ⋮");},manual?90000:45000);
    }
    void hangUp(long id){if(matches(id))hangUp();}
    void hangUp(){
        if(!busy()||ending)return;
        if(requested&&targetReady()&&port!=null){
            ending=true;pending=false;state("CONNECTING","Anruf wird beendet …");send("dotEnd");
            final long id=token;handler.postDelayed(()->{if(matches(id)&&ending)finish("IDLE",idleText());},1800);
        }else finish("IDLE",idleText());
    }
    private void abort(String why){finish("ERROR",why);}
    private void finish(String p,String message){
        boolean hadCall=busy();
        if(hadCall)previousTrace=currentTrace();
        token=0;service=null;pending=false;manual=false;armed=false;requested=false;ending=false;sawOpen=false;missingEnd=0;callStartedAt=0;
        closeSession();destination=dotDestination();showWeb=false;
        if(hadCall)app.stopService(new Intent(app,DotCallService.class));
        state(p,message);report(p.equals("ERROR")?message:"Anruf beendet");
        if(hadCall)Log.i(TAG,previousTrace.replace('\n',' '));
        if(hadCall&&p.equals("IDLE")&&visible()&&resumed)handler.post(()->{if(!busy()){trace.begin(SystemClock.elapsedRealtime());prepare();}});
    }
    private void closeSession(){
        handler.removeCallbacks(expireWarm);disableFilter();
        generation++;opening=false;ready=false;openControl=false;loaded=false;snapshotAt=0;blanks=0;
        port=null;GeckoSession old=session;session=null;current="";
        if(old!=null){
            if(view!=null&&view.getSession()==old)try{view.releaseSession();}catch(RuntimeException ignored){}
            if(old.isOpen()){old.setActive(false);old.close();}
        }
    }
    private void needLogin(String location){
        boolean resume=resumeAfterLogin||busy();boolean wasCall=busy();boolean hadCapture=armed;
        if(wasCall){token=0;service=null;armed=false;pending=false;requested=false;ending=false;sawOpen=false;manual=false;callStartedAt=0;
            app.stopService(new Intent(app,DotCallService.class));}
        handler.removeCallbacks(expireWarm);disableFilter();
        setup=true;resumeAfterLogin=resume;authSeen=!OriginPolicy.chatPage(location);redirected=false;showWeb=true;
        if(hadCapture||!visible()){
            closeSession();destination=LOGIN;
            if(visible())openSession();
        }
        state("IDLE","Bitte anmelden");report("Anmeldung erforderlich");
    }
    private void consumeDeferred(){
        if(!deferredStart||!visible()||!resumed||busy())return;
        deferredStart=false;Ui owner=ui;
        handler.post(()->{if(ui==owner&&resumed&&!busy())owner.requestStart(false);});
    }

    private void openSession(){
        if((!visible()&&!busy())||session!=null||opening)return;
        opening=true;final int attempt=++generation;
        try{
            new StartupRecovery(app).stage("gecko-runtime");
            mark("Runtime Start");
            if(runtime==null){
                runtime=GeckoRuntime.create(app,new GeckoRuntimeSettings.Builder().javaScriptEnabled(true)
                    .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_LIGHT).remoteDebuggingEnabled(false).consoleOutput(false).build());
                try{runtime.warmUp();mark("Warm-up angefordert");}catch(RuntimeException|LinkageError ignored){}
            }
            mark("Runtime erstellt");
            try{new GeckoWebExecutor(runtime).speculativeConnect("https://chatgpt.com/");mark("Preconnect angefordert");}
            catch(RuntimeException|LinkageError ignored){}
            if(installedExtension!=null){mark("Erweiterung");createSession(installedExtension);}
            else runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/labvoice/",EXT)
                .accept(ext->handler.post(()->{
                    if(installedExtension==null){installedExtension=ext;connectFilter(ext);}
                    if(attempt!=generation)return;mark("Erweiterung");createSession(installedExtension);
                }),error->handler.post(()->{if(attempt==generation){opening=false;abort("Browser-Erweiterung nicht verfügbar");}}));
        }catch(RuntimeException|LinkageError e){opening=false;Log.e(TAG,"Gecko start failed: "+e.getClass().getSimpleName());abort("Browserstart fehlgeschlagen · ⋮");}
    }
    private void createSession(WebExtension ext){
        if((!visible()&&!busy())||session!=null)return;
        try{
            new StartupRecovery(app).stage("gecko-session");
            if(ui!=null&&view==null)view=ui.browserView();
            GeckoSession created=new GeckoSession(new GeckoSessionSettings.Builder().allowJavascript(true).usePrivateMode(false)
                .userAgentMode(desktop?GeckoSessionSettings.USER_AGENT_MODE_DESKTOP:GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(desktop&&!compact?GeckoSessionSettings.VIEWPORT_MODE_DESKTOP:GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .suspendMediaWhenInactive(false).build());
            session=created;current="";
            created.setNavigationDelegate(navigation);created.setPermissionDelegate(permissions);
            created.setContentDelegate(new GeckoSession.ContentDelegate(){
                @Override public void onCrash(GeckoSession source){if(source==session)abort("Browser gestoppt · ⋮");}
                @Override public void onKill(GeckoSession source){if(source==session)abort("Browser gestoppt · ⋮");}
            });
            created.setProgressDelegate(new GeckoSession.ProgressDelegate(){
                @Override public void onPageStart(GeckoSession source,String url){
                    if(source==session){loaded=false;blanks=0;ready=false;openControl=false;snapshotAt=0;mark("Seitenstart");report("Lade Seite");}
                }
                @Override public void onPageStop(GeckoSession source,boolean success){
                    if(source!=session)return;loaded=success;mark("Seitenende");report(success?"Dokument geladen":"Ladevorgang abgebrochen");
                }
            });
            created.getWebExtensionController().setMessageDelegate(ext,new WebExtension.MessageDelegate(){
                @Override public void onConnect(WebExtension.Port connected){
                    if(created!=session||!valid(connected)){connected.disconnect();return;}
                    port=connected;mark("JS-Bridge");
                    connected.setDelegate(new WebExtension.PortDelegate(){
                        @Override public void onPortMessage(Object msg,WebExtension.Port source){
                            if(source==port&&valid(source)&&msg instanceof JSONObject)accept((JSONObject)msg);
                        }
                        @Override public void onDisconnect(WebExtension.Port source){
                            if(source==port){port=null;ready=false;openControl=false;
                                if(busy()&&!ending)state("CONNECTING","Verbindung wird geprüft");}
                        }
                    });send("inspect");
                }
            },"watch8LabVoice");
            created.open(runtime);mark("Session angefordert");
            if(view!=null)view.setSession(created);
            created.setActive(true);created.setFocused(visible());loadPrepared();
        }catch(RuntimeException|LinkageError e){Log.e(TAG,"Session start failed: "+e.getClass().getSimpleName());abort("Browserstart fehlgeschlagen · ⋮");}
    }
    private boolean valid(WebExtension.Port p){return p.sender.session==session&&p.sender.isTopLevel()&&OriginPolicy.chatPage(p.sender.url);}
    private void send(String action){
        if(port==null||!valid(port))return;
        if(!action.equals("inspect")&&(!busy()||!targetReady()))return;
        try{JSONObject msg=new JSONObject();msg.put("action",action);if(!action.equals("inspect"))msg.put("dotPath",URI.create(dot).getRawPath());port.postMessage(msg);}catch(Exception ignored){}
    }
    private void accept(JSONObject msg){
        if((!visible()&&!busy())||!"snapshot".equals(msg.optString("kind")))return;
        snapshotAt=SystemClock.elapsedRealtime();
        String selected=OriginPolicy.dotUrl(current);
        if(setup&&dot.isEmpty()&&!selected.isEmpty()&&msg.optBoolean("dotReady")&&!msg.optBoolean("login")){
            remember(selected);destination=selected;
        }
        ready=targetReady()&&msg.optBoolean("dotReady");
        openControl=targetReady()&&msg.optBoolean("dotOpen");
        if(ready)mark("Anruftaste");
        if(msg.optBoolean("login")&&!ready&&!openControl&&!armed){needLogin(current);return;}
        if(setup&&ready){
            boolean call=resumeAfterLogin;
            setup=false;authSeen=false;redirected=false;resumeAfterLogin=false;
            showWeb=false;state("READY","Dot bereit");deferredStart=call;consumeDeferred();
        }
        if(ending){if(!openControl)finish("IDLE",idleText());return;}
        if(!busy()&&!setup&&!showWeb&&visible()&&ready&&!"READY".equals(phase))state("READY","Dot bereit");
        tryStart();
        if(msg.optBoolean("ready")&&loaded){
            if(!msg.optBoolean("content"))blanks++;else blanks=0;
            if(blanks>=3)report("Inhalt fehlt · JS-Fehler "+Math.max(0,Math.min(999,msg.optInt("errors")))+" · Breite "+Math.max(0,Math.min(4096,msg.optInt("width"))));
            else if(!busy())report(ready?"Dot-Anruftaste erkannt":"Dot-Anruftasten: "+Math.max(0,Math.min(9,msg.optInt("dotStartCount"))));
        }
        if(!busy()||!armed)return;
        String result=msg.optString("result");
        if("CONTROL_MISSING".equals(result)||"WRONG_PAGE".equals(result)){abort("Anruftaste nicht erkannt · ⋮");return;}
        if(openControl){
            sawOpen=true;requested=true;missingEnd=0;missingSince=0;mark("Anruf sichtbar");
            if(callStartedAt==0)callStartedAt=System.currentTimeMillis();
            if(manual){manual=false;showWeb=false;}
        }else if(sawOpen&&ready){
            if(missingEnd++==0)missingSince=snapshotAt;
            if(missingEnd>=2&&snapshotAt-missingSince>=700){finish("IDLE",idleText());return;}
        }else {missingEnd=0;missingSince=0;}
        if(openControl&&msg.optBoolean("connected")){
            mark("WebRTC");state("CONNECTED","Verbunden");report("WebRTC verbunden");
        }else if(openControl&&msg.optBoolean("dotTimer")&&!msg.optBoolean("failed")){
            mark("Timer");state("CONNECTED","Anruf läuft");report("Anruftimer aktiv – Audio unbestätigt");
        }else if(msg.optBoolean("failed")){
            state("ERROR","Verbindung gestört");report("WebRTC fehlgeschlagen");
        }else if(openControl){
            state("CONNECTING","Anruf wird verbunden …");report("Anruf geöffnet – Audio unbestätigt");
        }else if(!sawOpen&&!manual){state("CONNECTING","Dot wird angerufen …");}
    }

    private final GeckoSession.NavigationDelegate navigation=new GeckoSession.NavigationDelegate(){
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession source,LoadRequest request){
            if(source!=session||!OriginPolicy.navigation(request.uri)){
                if(source==session)report("Navigation blockiert");return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            if(request.target==TARGET_WINDOW_NEW){
                handler.post(()->{if(source==session&&!armed)source.loadUri(request.uri);});return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
        @Override public void onLocationChange(GeckoSession source,String url,List<GeckoSession.PermissionDelegate.ContentPermission> permissions,Boolean gesture){
            if(source!=session)return;current=url==null?"":url;
            if(!OriginPolicy.navigation(current))return;
            if(!OriginPolicy.chatPage(current)){needLogin(current);return;}
            if(busy()&&armed&&!targetReady()){abort("Dot-Seite gewechselt");return;}
            if(setup&&authSeen&&!redirected){
                redirected=true;String next=dotDestination();
                if(!targetReady()&&!(dot.isEmpty()&&current.equals(DOTS))){
                    destination=next;handler.post(()->{if(source==session)source.loadUri(next);});
                }
            }
            report(OriginPolicy.host(current));
        }
        @Override public GeckoResult<String> onLoadError(GeckoSession source,String uri,WebRequestError error){
            if(source==session)abort("Seite nicht erreichbar · ⋮");return null;
        }
    };
    private boolean capture(GeckoSession source,String uri){
        return source==session&&targetReady()&&CallAccess.mayCapture(busy(),service!=null,armed,ending,micGranted())
            &&OriginPolicy.capture(uri,current,true,true,true);
    }
    private final GeckoSession.PermissionDelegate permissions=new GeckoSession.PermissionDelegate(){
        @Override public void onAndroidPermissionsRequest(GeckoSession source,String[] wanted,Callback callback){
            if(!capture(source,current)||wanted==null||wanted.length==0){callback.reject();return;}
            for(String p:wanted)if(!Manifest.permission.RECORD_AUDIO.equals(p)){callback.reject();return;}callback.grant();
        }
        @Override public void onMediaPermissionRequest(GeckoSession source,String uri,MediaSource[] video,MediaSource[] audio,MediaCallback callback){
            if(!capture(source,uri)||(video!=null&&video.length>0)||audio==null){callback.reject();report("Media abgelehnt");return;}
            for(MediaSource m:audio)if(m.type==MediaSource.TYPE_AUDIO&&m.source==MediaSource.SOURCE_MICROPHONE){callback.grant((MediaSource)null,m);report("Mikrofon freigegeben");return;}
            callback.reject();report("Kein Mikrofon gefunden");
        }
        @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession source,ContentPermission p){
            boolean allow=capture(source,p.uri)&&(p.permission==PERMISSION_AUTOPLAY_AUDIBLE||p.permission==PERMISSION_AUTOPLAY_INAUDIBLE);
            return GeckoResult.fromValue(allow?ContentPermission.VALUE_ALLOW:ContentPermission.VALUE_DENY);
        }
    };
}
