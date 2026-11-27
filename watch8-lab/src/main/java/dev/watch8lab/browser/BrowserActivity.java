package dev.watch8lab.browser;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.List;
import org.json.JSONObject;
import org.mozilla.geckoview.*;

public final class BrowserActivity extends Activity {
    private static final String TAG="DotLab";
    private static final String DOTS="https://chatgpt.com/dots", LOGIN="https://chatgpt.com/auth/login";
    private static final String EXT="watch8-lab-voice@local";
    private static final int REQUEST_MIC=71;
    private static GeckoRuntime runtime;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private GeckoView web;
    private GeckoSession session;
    private WebExtension.Port port;
    private LinearLayout orbScreen;
    private VoiceOrb orb;
    private TextView status,hint;
    private Button callButton,endButton;
    private boolean widgetCallPending;
    private boolean desktop=true,compact=false,foreground,resumed,opening,canGoBack;
    private boolean micArmed,requested,pendingStart,voiceReady,voiceOpen,pageContent,loaded;
    private boolean firstLaunch,autoCall,ending,sawOpen,permissionGrantedPending;
    private boolean setupFlow,authSeen,redirected,resumeAfterLogin;
    private int permissionPurpose,generation,blanks,missingEnd;
    private long started,snapshotAt;
    private String dotLink="",destination=DOTS,current="",phase="IDLE",lastReport="";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        dotLink=OriginPolicy.dotUrl(getPreferences(MODE_PRIVATE).getString("personalDotLink",""));
        autoCall=getPreferences(MODE_PRIVATE).getBoolean("autoCall",true);
        desktop=getPreferences(MODE_PRIVATE).getBoolean("desktop",true);
        compact=getPreferences(MODE_PRIVATE).getBoolean("compact",false);
        firstLaunch=state==null;
        widgetCallPending=DotWidgetProvider.ACTION_CALL.equals(getIntent().getAction());
        if(widgetCallPending)setIntent(new Intent(this,BrowserActivity.class));
        destination=dotDestination();
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        LinearLayout browser=new LinearLayout(this);
        browser.setOrientation(LinearLayout.VERTICAL);browser.setBackgroundColor(Color.BLACK);
        root.addView(browser,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);bar.setPadding(dp(12),0,dp(12),0);
        Button returnOrb=button("Zur Kugel"),webMenu=button("⋮");
        webMenu.setContentDescription("Einstellungen");
        bar.addView(returnOrb,new LinearLayout.LayoutParams(-2,dp(48)));
        bar.addView(webMenu,new LinearLayout.LayoutParams(dp(48),dp(48)));
        browser.addView(bar);
        web=new GeckoView(this);web.setBackgroundColor(Color.BLACK);
        browser.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        status=label("",13);status.setPadding(dp(12),dp(8),dp(12),dp(10));browser.addView(status);
        orbScreen=new LinearLayout(this);orbScreen.setOrientation(LinearLayout.VERTICAL);
        orbScreen.setGravity(Gravity.CENTER);orbScreen.setBackgroundColor(Color.BLACK);
        orbScreen.setClickable(true);orbScreen.setPadding(dp(20),dp(8),dp(20),dp(20));
        root.addView(orbScreen,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout top=new FrameLayout(this);
        Button settings=button("⋮");settings.setTextSize(27);settings.setContentDescription("Einstellungen");
        settings.setBackgroundColor(Color.TRANSPARENT);
        top.addView(settings,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.END|Gravity.CENTER_VERTICAL));
        orbScreen.addView(top,new LinearLayout.LayoutParams(-1,dp(48)));
        orb=new VoiceOrb(this);orbScreen.addView(orb,new LinearLayout.LayoutParams(-1,0,1));
        hint=label("",17);hint.setMinHeight(dp(50));hint.setPadding(dp(8),0,dp(8),dp(8));
        orbScreen.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout callControls=new LinearLayout(this);
        callControls.setGravity(Gravity.CENTER);
        callButton=button("Anrufen");endButton=button("Auflegen");
        callButton.setBackgroundTintList(ColorStateList.valueOf(0xff24684c));
        endButton.setBackgroundTintList(ColorStateList.valueOf(0xffa6343e));
        callButton.setTextColor(Color.WHITE);endButton.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,dp(54),1);
        left.setMarginEnd(dp(6));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(54),1);
        right.setMarginStart(dp(6));
        callControls.addView(callButton,left);callControls.addView(endButton,right);
        orbScreen.addView(callControls,new LinearLayout.LayoutParams(-1,dp(60)));
        setContentView(root);
        settings.setOnClickListener(this::menu);webMenu.setOnClickListener(this::menu);
        returnOrb.setOnClickListener(v->returnToOrb());
        orb.setClickable(false);orb.setFocusable(false);
        orb.setContentDescription("Animierte Dot-Kugel, zeigt den Anrufstatus");
        callButton.setOnClickListener(v->startCallFromUi());endButton.setOnClickListener(v->{if(active()&&!ending)endVoice();});
        render("IDLE",idleHint());report("Bereit");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(14);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(6),0,dp(6),0);return b;}
    private TextView label(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(0xffe4ebed);v.setGravity(Gravity.CENTER);return v;}
    private void report(String event){
        status.setText((desktop?(compact?"Desktop kompakt":"Desktop breit"):"Mobil")+(micArmed?" · Mic an":" · Mic aus")+"\n"+event);
        if(!event.equals(lastReport)){Log.i(TAG,event);lastReport=event;}
    }
    private void render(String value,String text){phase=value;hint.setText(text);orb.state(value,true);updateCallButtons();}
    private void updateCallButtons(){
        if(callButton==null||endButton==null)return;
        boolean busy=active()||permissionPurpose!=0;
        callButton.setEnabled(!busy);callButton.setAlpha(busy?.42f:1f);
        boolean mayEnd=active()&&!ending;
        endButton.setEnabled(mayEnd);endButton.setAlpha(mayEnd?1f:.42f);
    }
    private void showBrowser(){orbScreen.setVisibility(View.GONE);}
    private void showOrb(){orbScreen.setVisibility(View.VISIBLE);orbScreen.bringToFront();}
    private String dotDestination(){return dotLink.isEmpty()?DOTS:dotLink;}
    private String idleHint(){return dotLink.isEmpty()?"Dot einrichten":"Bereit";}
    private boolean targetReady(){return OriginPolicy.sameDot(current,dotLink);}
    private boolean hasMic(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private boolean active(){return requested||micArmed||pendingStart||ending;}
    private void returnToOrb(){
        setupFlow=false;resumeAfterLogin=false;authSeen=false;redirected=false;
        showOrb();if(!active())render("IDLE",idleHint());
    }
    private void openWeb(){
        showBrowser();
        if(session==null&&!opening){destination=dotDestination();open();}
    }
    private void beginLogin(boolean resume){
        close();setupFlow=true;authSeen=true;redirected=false;resumeAfterLogin=resume;
        destination=LOGIN;showBrowser();render("IDLE","Bitte anmelden");open();
    }
    private void configureDot(){
        EditText input=new EditText(this);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://chatgpt.com/dots/…");input.setText(dotLink);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Persönlicher Dot-Link").setView(input)
            .setPositiveButton("Speichern",null).setNegativeButton("Abbrechen",null)
            .setNeutralButton("Im Web wählen",(d,w)->{
                close();setupFlow=true;resumeAfterLogin=autoCall;authSeen=false;redirected=false;destination=DOTS;showBrowser();open();
            }).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String canonical=OriginPolicy.dotUrl(input.getText().toString().trim());
            if(canonical.isEmpty()){input.setError("Gültigen persönlichen Dot-Link eingeben");return;}
            dialog.dismiss();saveDot(canonical,autoCall);
        }));
        dialog.show();
    }
    private void rememberDot(String canonical){
        dotLink=canonical;getPreferences(MODE_PRIVATE).edit().putString("personalDotLink",canonical).apply();
    }
    private void saveDot(String raw,boolean call){
        String canonical=OriginPolicy.dotUrl(raw);
        if(canonical.isEmpty()){report("Keine persönliche Dot-Seite");return;}
        close();rememberDot(canonical);setupFlow=false;authSeen=false;redirected=false;resumeAfterLogin=false;
        destination=dotDestination();showOrb();render("IDLE",idleHint());report("Dot-Link lokal gespeichert");
        if(call)startCallFromUi();
    }
    private void startCallFromUi(){
        if(active()||permissionPurpose!=0)return;
        if(dotLink.isEmpty()){beginLogin(true);return;}
        if(!hasMic()){requestMic(1);return;}
        beginCall();
    }
    private void consumeWidgetCall(){
        if(!widgetCallPending||!foreground||!resumed)return;
        widgetCallPending=false;firstLaunch=false;
        if(active()||permissionPurpose!=0){showOrb();return;}
        startCallFromUi();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(DotWidgetProvider.ACTION_CALL.equals(intent.getAction())){
            widgetCallPending=true;
            setIntent(new Intent(this,BrowserActivity.class));
            consumeWidgetCall();
        }
    }
    private void requestMic(int purpose){
        if(permissionPurpose!=0)return;
        permissionPurpose=purpose;permissionGrantedPending=false;updateCallButtons();
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
    }
    private void beginCall(){
        if(!foreground||!resumed||active()||dotLink.isEmpty()||!hasMic())return;
        showOrb();
        if(session==null||!targetReady()){close();destination=dotDestination();}
        pendingStart=true;render("CONNECTING","Dot wird angerufen …");report("Anruf wird vorbereitet");
        if(session==null)open();
        tryPendingStart();
        final int attempt=generation;
        handler.postDelayed(()->{
            if(attempt==generation&&pendingStart)abortCall("Anruftaste nicht gefunden · ⋮");
        },30000);
    }
    private void tryPendingStart(){
        if(!foreground||!resumed||!pendingStart||!targetReady()||!voiceReady||port==null||SystemClock.elapsedRealtime()-snapshotAt>4000||!hasMic())return;
        pendingStart=false;armMic(true);
    }
    @Override protected void onStart(){
        super.onStart();foreground=true;
        if(session!=null){session.setActive(true);session.setFocused(true);send("inspect");}
        else if(orbScreen.getVisibility()!=View.VISIBLE)open();
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;
        if(permissionGrantedPending){
            int purpose=permissionPurpose;permissionPurpose=0;permissionGrantedPending=false;firstLaunch=false;
            if(purpose==1)beginCall();else if(purpose==2)armMic(false);
        }else if(widgetCallPending){
            consumeWidgetCall();
        }else if(firstLaunch){
            firstLaunch=false;
            if(dotLink.isEmpty())beginLogin(autoCall);
            else if(autoCall)startCallFromUi();
            else {destination=dotDestination();open();}
        }
        consumeWidgetCall();updateCallButtons();tryPendingStart();
    }
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onStop(){
        foreground=false;
        if(active()||opening){close();render("IDLE",idleHint());}
        else if(session!=null){session.setFocused(false);session.setActive(false);}
        super.onStop();
    }
    @Override protected void onDestroy(){close();super.onDestroy();}
    private void open(){
        if(!foreground||session!=null||opening)return;
        opening=true;int attempt=++generation;
        try{
            if(runtime==null)runtime=GeckoRuntime.create(getApplicationContext(),
                new GeckoRuntimeSettings.Builder().javaScriptEnabled(true).preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                    .remoteDebuggingEnabled(false).consoleOutput(false).build());
            runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/labvoice/",EXT)
                .accept(ext->runOnUiThread(()->{
                    if(attempt!=generation||!foreground)return;
                    opening=false;createSession(ext);
                }),error->runOnUiThread(()->{
                    if(attempt!=generation)return;opening=false;report("Voice-Diagnose konnte nicht geladen werden");createSession(null);
                }));
        }catch(RuntimeException e){opening=false;abortCall("Browserstart fehlgeschlagen");}
    }
    private void createSession(WebExtension ext){
        if(!foreground||session!=null)return;
        try{
            GeckoSession created=new GeckoSession(new GeckoSessionSettings.Builder().allowJavascript(true).usePrivateMode(false)
                .userAgentMode(desktop?GeckoSessionSettings.USER_AGENT_MODE_DESKTOP:GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(desktop&&!compact?GeckoSessionSettings.VIEWPORT_MODE_DESKTOP:GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .suspendMediaWhenInactive(true).build());
            session=created;current=destination;
            created.setNavigationDelegate(navigation);created.setPermissionDelegate(permissions);
            created.setContentDelegate(new GeckoSession.ContentDelegate(){
                @Override public void onCrash(GeckoSession source){failed(source);}
                @Override public void onKill(GeckoSession source){failed(source);}
            });
            created.setProgressDelegate(new GeckoSession.ProgressDelegate(){
                @Override public void onPageStart(GeckoSession source,String url){
                    if(source==session){loaded=false;blanks=0;voiceReady=false;voiceOpen=false;pageContent=false;snapshotAt=0;report("Lade Seite");}
                }
                @Override public void onPageStop(GeckoSession source,boolean success){
                    if(source!=session)return;
                    loaded=success;report(success?"Dokument geladen – Inhalt prüfen":"Ladevorgang abgebrochen");
                    int attempt=generation;
                    handler.postDelayed(()->{if(generation==attempt&&foreground&&port==null&&loaded)report("Keine Seiten-Diagnose – Webmodus prüfen");},7000);
                }
            });
            if(ext!=null)created.getWebExtensionController().setMessageDelegate(ext,new WebExtension.MessageDelegate(){
                @Override public void onConnect(WebExtension.Port connected){
                    if(created!=session||!valid(connected)){connected.disconnect();return;}
                    port=connected;
                    connected.setDelegate(new WebExtension.PortDelegate(){
                        @Override public void onPortMessage(Object msg,WebExtension.Port source){
                            if(source==port&&valid(source)&&msg instanceof JSONObject)accept((JSONObject)msg);
                        }
                        @Override public void onDisconnect(WebExtension.Port source){
                            if(source==port){port=null;voiceReady=false;voiceOpen=false;if(requested&&!ending)render("CONNECTING","Verbindung wird geprüft");}
                        }
                    });send("inspect");
                }
            },"watch8LabVoice");
            created.open(runtime);web.setSession(created);created.setActive(true);created.setFocused(true);created.loadUri(destination);
        }catch(RuntimeException e){abortCall("Browserstart fehlgeschlagen");}
    }
    private boolean valid(WebExtension.Port p){return p.sender.session==session&&p.sender.isTopLevel()&&OriginPolicy.chatPage(p.sender.url);}
    private void send(String action){
        if(port==null||!valid(port))return;
        try{JSONObject msg=new JSONObject();msg.put("action",action);if(!"inspect".equals(action))msg.put("dotPath",java.net.URI.create(dotLink).getRawPath());port.postMessage(msg);}catch(Exception ignored){}
    }
    private void accept(JSONObject msg){
        if(!foreground||!"snapshot".equals(msg.optString("kind")))return;
        snapshotAt=SystemClock.elapsedRealtime();
        String selected=OriginPolicy.dotUrl(current);
        if(setupFlow&&dotLink.isEmpty()&&!selected.isEmpty()&&msg.optBoolean("dotReady")&&!msg.optBoolean("login")){
            rememberDot(selected);destination=selected;
        }
        voiceReady=targetReady()&&msg.optBoolean("dotReady");
        voiceOpen=targetReady()&&msg.optBoolean("dotOpen");
        pageContent=msg.optBoolean("content");
        if(msg.optBoolean("login")&&!voiceReady&&!voiceOpen&&!requested&&!micArmed){
            resumeAfterLogin=resumeAfterLogin||pendingStart;
            pendingStart=false;setupFlow=true;showBrowser();render("IDLE","Bitte anmelden");report("Anmeldung erforderlich");return;
        }
        if(setupFlow&&voiceReady){
            boolean call=resumeAfterLogin;
            setupFlow=false;authSeen=false;redirected=false;resumeAfterLogin=false;
            showOrb();render("IDLE",idleHint());
            if(call&&resumed&&!active())handler.post(()->{if(foreground&&resumed&&!active())startCallFromUi();});
        }
        if(micArmed&&!requested&&!ending&&voiceOpen){requested=true;started=SystemClock.elapsedRealtime();showOrb();}
        if(ending){if(!voiceOpen)finishCall();return;}
        tryPendingStart();
        if(msg.optBoolean("ready")&&loaded){
            if(!pageContent)blanks++;else blanks=0;
            if(blanks>=3)report("Inhalt fehlt · JS-Fehler "+Math.max(0,Math.min(999,msg.optInt("errors")))+" · Breite "+Math.max(0,Math.min(4096,msg.optInt("width"))));
            else if(pageContent&&!requested)report(voiceReady?"Dot-Anruftaste erkannt":"Dot-Anruftasten: "+Math.max(0,Math.min(9,msg.optInt("dotStartCount"))));
        }
        if(!requested)return;
        if("CONTROL_MISSING".equals(msg.optString("result"))||"WRONG_PAGE".equals(msg.optString("result"))){abortCall("Anruftaste nicht gefunden · ⋮");return;}
        if(voiceOpen){sawOpen=true;missingEnd=0;}
        else if(sawOpen&&voiceReady&&++missingEnd>=2){finishCall();return;}
        if(voiceOpen&&msg.optBoolean("connected")){
            render("CONNECTED","Verbunden");report("Anruf-Oberfläche und WebRTC aktiv");
        }else if(voiceOpen&&msg.optBoolean("dotTimer")&&!msg.optBoolean("failed")){
            render("CONNECTED","Anruf läuft");report("Anrufdauer läuft – Audio unbestätigt");
        }else if(msg.optBoolean("failed")){
            render("ERROR","Verbindung gestört");report("WebRTC fehlgeschlagen");
        }else if(voiceOpen){
            render("CONNECTING","Anruf wird verbunden …");report("Anruf geöffnet – Audio unbestätigt");
        }else if(SystemClock.elapsedRealtime()-started>30000&&!sawOpen){
            abortCall("Anruf nicht bestätigt · ⋮");
        }else if(!sawOpen){
            render("CONNECTING","Dot wird angerufen …");report("Anruf angefordert");
        }
    }
    private void failed(GeckoSession source){if(source==session)abortCall("Browser gestoppt · ⋮");}
    private void abortCall(String message){
        close();destination=dotDestination();render("ERROR",message);report(message);
    }
    private void close(){
        generation++;opening=false;handler.removeCallbacksAndMessages(null);requested=false;micArmed=false;pendingStart=false;ending=false;
        sawOpen=false;missingEnd=0;voiceReady=false;voiceOpen=false;loaded=false;pageContent=false;snapshotAt=0;blanks=0;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        port=null;GeckoSession old=session;session=null;canGoBack=false;current="";
        if(old!=null){try{web.releaseSession();}catch(RuntimeException ignored){}if(old.isOpen()){old.setActive(false);old.close();}}
        updateCallButtons();
    }
    private void finishCall(){close();destination=dotDestination();showOrb();render("IDLE",idleHint());report("Anruf beendet");}
    private void endVoice(){
        if(ending)return;
        if(requested&&port!=null&&targetReady()){
            ending=true;pendingStart=false;render("CONNECTING","Anruf wird beendet …");send("dotEnd");
            int attempt=generation;handler.postDelayed(()->{if(attempt==generation&&ending)finishCall();},1500);
        }else finishCall();
    }
    private void setBrowserMode(boolean desktopMode,boolean compactMode){
        close();desktop=desktopMode;compact=compactMode;
        getPreferences(MODE_PRIVATE).edit().putBoolean("desktop",desktop).putBoolean("compact",compact).apply();
        destination=dotDestination();showBrowser();open();
    }
    private void menu(View anchor){
        PopupMenu p=new PopupMenu(this,anchor);
        p.getMenu().add(0,1,0,"ChatGPT anmelden");
        p.getMenu().add(0,2,1,"Dot-Link einrichten");
        p.getMenu().add(0,3,2,autoCall?"Auto-Anruf: an":"Auto-Anruf: aus").setCheckable(true).setChecked(autoCall);
        p.getMenu().add(0,4,3,"Browser / Diagnose");
        if(orbScreen.getVisibility()!=View.VISIBLE){
            if(!OriginPolicy.dotUrl(current).isEmpty())p.getMenu().add(0,5,4,"Aktuellen Dot speichern");
            p.getMenu().add(0,6,5,micArmed?"Mikrofon aus":"Mikrofon erlauben");
            p.getMenu().add(0,7,6,"Desktop breit");
            p.getMenu().add(0,8,7,"Desktop kompakt");
            p.getMenu().add(0,9,8,"Mobile Website");
        }
        p.getMenu().add(0,11,9,"Widget zum Startbildschirm");
        p.getMenu().add(0,10,10,"Info · 0.5.0").setEnabled(false);
        p.setOnMenuItemClickListener(item->{
            switch(item.getItemId()){
                case 1:beginLogin(autoCall);return true;
                case 2:if(active())finishCall();configureDot();return true;
                case 3:autoCall=!autoCall;getPreferences(MODE_PRIVATE).edit().putBoolean("autoCall",autoCall).apply();return true;
                case 4:openWeb();return true;
                case 5:saveDot(current,autoCall);return true;
                case 6:if(micArmed)endVoice();else if(!targetReady())report("Persönlichen Dot öffnen und speichern");else if(!hasMic())requestMic(2);else armMic(false);return true;
                case 7:setBrowserMode(true,false);return true;
                case 8:setBrowserMode(true,true);return true;
                case 9:setBrowserMode(false,true);return true;
                case 11:pinWidget();return true;
                default:return false;
            }
        });p.show();
    }
    private void pinWidget(){
        AppWidgetManager manager=AppWidgetManager.getInstance(this);
        if(manager.isRequestPinAppWidgetSupported()){
            if(!manager.requestPinAppWidget(new ComponentName(this,DotWidgetProvider.class),null,null))
                Toast.makeText(this,"Widget über den Startbildschirm hinzufügen",Toast.LENGTH_LONG).show();
        }else Toast.makeText(this,"Startbildschirm lange drücken → Widgets → Dots Lab",Toast.LENGTH_LONG).show();
    }
    private void armMic(boolean auto){
        if(!foreground||!resumed||session==null||!targetReady()||!hasMic())return;
        if(auto&&(!voiceReady||port==null||SystemClock.elapsedRealtime()-snapshotAt>4000)){abortCall("Anruftaste nicht verfügbar · ⋮");return;}
        micArmed=true;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        requested=auto;started=SystemClock.elapsedRealtime();
        if(auto){
            render("CONNECTING","Dot wird angerufen …");send("dotStart");
            int attempt=generation;
            handler.postDelayed(()->{if(attempt==generation&&requested&&!ending&&!sawOpen)abortCall("Anruf nicht bestätigt · ⋮");},30000);
        }else {report("Mikrofon bereit – Anruf manuell starten");updateCallButtons();}
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] grants){
        super.onRequestPermissionsResult(code,names,grants);
        if(code!=REQUEST_MIC)return;
        if(grants.length==1&&grants[0]==PackageManager.PERMISSION_GRANTED){
            if(foreground&&resumed){int purpose=permissionPurpose;permissionPurpose=0;if(purpose==1)beginCall();else if(purpose==2)armMic(false);updateCallButtons();}
            else permissionGrantedPending=true;
        }else{permissionPurpose=0;permissionGrantedPending=false;render("ERROR","Mikrofon nicht erlaubt");report("Mikrofon verweigert");}
    }
    private boolean capture(GeckoSession source,String uri){
        return source==session&&targetReady()&&!ending&&resumed&&OriginPolicy.capture(uri,current,foreground,micArmed,hasMic());
    }
    private final GeckoSession.NavigationDelegate navigation=new GeckoSession.NavigationDelegate(){
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession source,LoadRequest request){
            if(source!=session||!OriginPolicy.navigation(request.uri)){
                if(source==session)report("Navigation blockiert");return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            if(request.target==TARGET_WINDOW_NEW){
                web.post(()->{if(source==session&&!micArmed&&!requested)source.loadUri(request.uri);});return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
        @Override public void onLocationChange(GeckoSession source,String url,List<GeckoSession.PermissionDelegate.ContentPermission> permissions,Boolean gesture){
            if(source!=session)return;current=url==null?"":url;
            if(!OriginPolicy.chatPage(current)){
                if(!OriginPolicy.navigation(current))return;
                resumeAfterLogin=resumeAfterLogin||pendingStart;
                pendingStart=false;setupFlow=true;authSeen=true;showBrowser();render("IDLE","Bitte anmelden");
                if(micArmed||requested||ending){
                    String next=current;close();destination=next;web.post(()->open());
                }
            }else if((micArmed||requested||ending)&&!targetReady()){
                abortCall("Dot-Seite gewechselt");return;
            }else if(setupFlow&&authSeen&&!redirected){
                redirected=true;
                String next=dotDestination();
                if(!targetReady()&&!(dotLink.isEmpty()&&current.equals(DOTS))){
                    destination=next;web.post(()->{if(source==session)source.loadUri(next);});
                }
            }
            report(OriginPolicy.navigation(current)?OriginPolicy.host(current):"Unbekannte Adresse");
        }
        @Override public void onCanGoBack(GeckoSession source,boolean value){if(source==session)canGoBack=value;}
        @Override public GeckoResult<String> onLoadError(GeckoSession source,String uri,WebRequestError error){
            if(source==session){pendingStart=false;report("Ladefehler – WLAN prüfen");render("ERROR","Seite nicht erreichbar · ⋮");}return null;
        }
    };
    private final GeckoSession.PermissionDelegate permissions=new GeckoSession.PermissionDelegate(){
        @Override public void onAndroidPermissionsRequest(GeckoSession source,String[] wanted,Callback callback){
            if(!capture(source,current)||wanted==null||wanted.length==0){callback.reject();return;}
            for(String p:wanted)if(!Manifest.permission.RECORD_AUDIO.equals(p)){callback.reject();return;}callback.grant();
        }
        @Override public void onMediaPermissionRequest(GeckoSession source,String uri,MediaSource[] video,MediaSource[] audio,MediaCallback callback){
            if(!capture(source,uri)||(video!=null&&video.length>0)||audio==null){callback.reject();report("Media abgelehnt");return;}
            for(MediaSource m:audio)if(m.type==MediaSource.TYPE_AUDIO&&m.source==MediaSource.SOURCE_MICROPHONE){callback.grant((MediaSource)null,m);report("Mikrofon an Webseite freigegeben");return;}
            callback.reject();report("Kein Mikrofon gefunden");
        }
        @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession source,ContentPermission p){
            boolean allow=capture(source,p.uri)&&(p.permission==PERMISSION_AUTOPLAY_AUDIBLE||p.permission==PERMISSION_AUTOPLAY_INAUDIBLE);
            return GeckoResult.fromValue(allow?ContentPermission.VALUE_ALLOW:ContentPermission.VALUE_DENY);
        }
    };
    @Override public void onBackPressed(){
        if(active()){showOrb();} // Back is not a hang-up gesture; use the explicit red control.
        else if(orbScreen.getVisibility()!=View.VISIBLE)returnToOrb();
        else super.onBackPressed();
    }
}
