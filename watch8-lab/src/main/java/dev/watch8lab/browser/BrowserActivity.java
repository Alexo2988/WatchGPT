package dev.watch8lab.browser;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
    private static final String TAG="Watch8Lab";
    private static final String CHAT="https://chatgpt.com/", DOTS="https://chatgpt.com/dots", LOGIN="https://chatgpt.com/auth/login";
    private static final String EXT="watch8-lab-voice@local";
    private static final int REQUEST_MIC=71;
    private static GeckoRuntime runtime;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private GeckoView web;
    private GeckoSession session;
    private WebExtension.Port port;
    private FrameLayout root;
    private LinearLayout orbScreen;
    private VoiceOrb orb;
    private TextView status, hint, heading, orbStatus;
    private boolean desktop, compact=false, dotMode, foreground, micArmed, canGoBack, opening;
    private boolean startAfterPermission, requested, voiceReady, voiceOpen, pageContent, loaded;
    private long started, snapshotAt;
    private boolean pendingStart;
    private String dotLink="";
    private int generation, blanks;
    private String destination=CHAT,current=CHAT,phase="IDLE",lastReport="";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        dotLink=OriginPolicy.dotUrl(getPreferences(MODE_PRIVATE).getString("personalDotLink",""));
        dotMode=getPreferences(MODE_PRIVATE).getBoolean("dotMode",true);desktop=dotMode;
        if(state!=null){dotMode=state.getBoolean("dots");desktop=state.getBoolean("desktop");compact=state.getBoolean("compact",false);}
        destination=dotMode?dotDestination():CHAT;
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        LinearLayout browser=new LinearLayout(this);browser.setOrientation(LinearLayout.VERTICAL);browser.setBackgroundColor(Color.BLACK);
        root.addView(browser,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER);bar.setPadding(dp(12),dp(8),dp(12),0);
        Button chat=button("Chat"),dots=button("Dots"),back=button("Kugel"),opts=button("⋮");
        for(Button b:new Button[]{chat,dots,back})bar.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
        bar.addView(opts,new LinearLayout.LayoutParams(dp(48),dp(48)));browser.addView(bar);
        web=new GeckoView(this);web.setBackgroundColor(Color.BLACK);
        browser.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        status=label("",13);status.setPadding(dp(25),dp(1),dp(25),dp(11));browser.addView(status);
        orbScreen=new LinearLayout(this);orbScreen.setOrientation(LinearLayout.VERTICAL);orbScreen.setGravity(Gravity.CENTER);
        orbScreen.setBackgroundColor(Color.BLACK);orbScreen.setClickable(true);orbScreen.setPadding(dp(24),dp(24),dp(24),dp(24));
        root.addView(orbScreen,new FrameLayout.LayoutParams(-1,-1));
        heading=label("",20);orbScreen.addView(heading,new LinearLayout.LayoutParams(-1,dp(48)));
        orb=new VoiceOrb(this);orbScreen.addView(orb,new LinearLayout.LayoutParams(-1,0,1));
        hint=label("",18);hint.setMinHeight(dp(48));orbScreen.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        orbStatus=label("",12);orbStatus.setPadding(0,dp(8),0,dp(12));orbScreen.addView(orbStatus,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);
        Button mode=button("Wechsel"),show=button("Web"),login=button("Anmelden"),settings=button("⋮");
        controls.addView(mode,new LinearLayout.LayoutParams(0,dp(48),1));
        controls.addView(show,new LinearLayout.LayoutParams(0,dp(48),1));
        controls.addView(login,new LinearLayout.LayoutParams(0,dp(48),1));
        controls.addView(settings,new LinearLayout.LayoutParams(dp(44),dp(48)));
        orbScreen.addView(controls,new LinearLayout.LayoutParams(-1,dp(52)));
        TextView version=label("Dots Lab Android · 0.3.1",11);orbScreen.addView(version,new LinearLayout.LayoutParams(-1,dp(24)));
        setContentView(root);
        chat.setOnClickListener(v->{select(false);showBrowser();});
        dots.setOnClickListener(v->{select(true);openWeb();});
        back.setOnClickListener(v->showOrb());
        opts.setOnClickListener(this::menu);settings.setOnClickListener(this::menu);
        mode.setOnClickListener(v->select(!dotMode));show.setOnClickListener(v->openWeb());
        login.setOnClickListener(v->{navigate(LOGIN,desktop,compact);showBrowser();});
        orb.setOnClickListener(v->orbTap());orb.setOnLongClickListener(v->{menu(settings);return true;});
        GestureDetector gestures=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(android.view.MotionEvent e){return true;}
            @Override public boolean onSingleTapUp(android.view.MotionEvent e){return orb.performClick();}
            @Override public void onLongPress(android.view.MotionEvent e){orb.performLongClick();}
            @Override public boolean onFling(android.view.MotionEvent a,android.view.MotionEvent b,float vx,float vy){
                if(a!=null&&b!=null&&Math.abs(b.getX()-a.getX())>dp(35)&&Math.abs(vx)>Math.abs(vy)){select(!dotMode);return true;}return false;
            }
        });
        orb.setOnTouchListener((v,e)->{gestures.onTouchEvent(e);return true;});
        render("IDLE",idleHint());
        report("Bereit");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(14);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);return b;}
    private TextView label(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(0xffe4ebed);v.setGravity(Gravity.CENTER);return v;}
    private void report(String event){
        status.setText((desktop?(compact?"Desktop kompakt":"Desktop breit"):"Mobil")+(micArmed?" · Mic an":" · Mic aus")+"\n"+event);
        if(orbStatus!=null)orbStatus.setText((desktop?(compact?"Desktop kompakt":"Desktop breit"):"Mobil")+(micArmed?" · Mic an":" · Mic aus")+"\n"+event);
        if(!event.equals(lastReport)){Log.i(TAG,event);lastReport=event;}
    }
    private void render(String value,String text){phase=value;heading.setText(dotMode?"MEIN DOT":"CHATGPT LIVE");hint.setText(text);orb.state(value,dotMode);}
    private void showBrowser(){orbScreen.setVisibility(View.GONE);}
    private void showOrb(){orbScreen.setVisibility(View.VISIBLE);orbScreen.bringToFront();}
    private String dotDestination(){return dotLink.isEmpty()?DOTS:dotLink;}
    private String idleHint(){return dotMode?(dotLink.isEmpty()?"Dot-Link einrichten":"Antippen zum Anrufen"):"Antippen zum Sprechen";}
    private boolean targetReady(){return dotMode?OriginPolicy.sameDot(current,dotLink):OriginPolicy.chatPage(current)&&OriginPolicy.dotUrl(current).isEmpty();}
    private void openWeb(){
        showBrowser();
        if(session==null&&!opening){destination=dotMode?dotDestination():CHAT;open();}
    }
    private void select(boolean dot){
        if(!foreground)return;
        close();dotMode=dot;compact=false;desktop=dot;
        destination=dot?dotDestination():CHAT;
        getPreferences(MODE_PRIVATE).edit().putBoolean("dotMode",dot).apply();
        render("IDLE",idleHint());showOrb();
        // Dots are lazy-loaded from the saved deep link only when requested.
        if(!dot)open();
    }
    private void configureDot(){
        EditText input=new EditText(this);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://chatgpt.com/dots/…");input.setText(dotLink);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Persönlicher Dot-Link").setView(input)
            .setPositiveButton("Speichern",null).setNegativeButton("Abbrechen",null)
            .setNeutralButton("Im Web wählen",(d,w)->{select(true);openWeb();}).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String canonical=OriginPolicy.dotUrl(input.getText().toString().trim());
            if(canonical.isEmpty()){input.setError("Gültigen persönlichen Dot-Link eingeben");return;}
            saveDot(canonical);dialog.dismiss();
        }));
        dialog.show();
    }
    private void saveDot(String raw){
        String canonical=OriginPolicy.dotUrl(raw);
        if(canonical.isEmpty()){report("Keine persönliche Dot-Seite");return;}
        dotLink=canonical;getPreferences(MODE_PRIVATE).edit().putString("personalDotLink",canonical).apply();
        select(true);report("Dot-Link lokal gespeichert");
    }
    private void orbTap(){
        if(requested||micArmed||pendingStart||startAfterPermission){endVoice();return;}
        if(dotMode&&dotLink.isEmpty()){configureDot();return;}
        if(dotMode && (session==null||!targetReady())){
            close();destination=dotDestination();
        }
        if(!dotMode&&session==null)destination=CHAT;
        pendingStart=true;render("CONNECTING",dotMode?"Dot wird vorbereitet":"ChatGPT wird vorbereitet");
        if(session==null)open();
        tryPendingStart();
        final int attempt=generation;
        handler.postDelayed(()->{
            if(attempt==generation&&pendingStart){pendingStart=false;render("ERROR","Anruftaste fehlt · Web prüfen");report("Kein eindeutig erkannter Start");}
        },25000);
    }
    private void tryPendingStart(){
        if(!foreground||!pendingStart||!targetReady()||!voiceReady||port==null||SystemClock.elapsedRealtime()-snapshotAt>4000)return;
        pendingStart=false;startAfterPermission=true;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
        else armMic();
    }
    @Override protected void onStart(){
        super.onStart();foreground=true;
        if(session==null){if(!dotMode||orbScreen.getVisibility()!=View.VISIBLE)open();}else{session.setActive(true);session.setFocused(true);send("inspect");}
    }
    @Override protected void onStop(){
        foreground=false;startAfterPermission=false;pendingStart=false;
        if(micArmed||requested){close();render("IDLE",idleHint());}
        else if(session!=null){session.setFocused(false);session.setActive(false);}
        else if(opening){generation++;opening=false;}
        super.onStop();
    }
    @Override protected void onDestroy(){close();super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putBoolean("dots",dotMode);out.putBoolean("desktop",desktop);out.putBoolean("compact",compact);}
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
        }catch(RuntimeException e){opening=false;report("Browserstart fehlgeschlagen");render("ERROR","Browserstart fehlgeschlagen");}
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
                    if(source==session){loaded=false;blanks=0;voiceReady=false;voiceOpen=false;pageContent=false;report("Lade Seite");}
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
                            if(source==port){port=null;voiceReady=false;voiceOpen=false;if(requested)render("CONNECTING","Seitenverbindung unterbrochen");}
                        }
                    });send("inspect");
                }
            },"watch8LabVoice");
            created.open(runtime);web.setSession(created);created.setActive(true);created.setFocused(true);created.loadUri(destination);
        }catch(RuntimeException e){close();report("Browserstart fehlgeschlagen");render("ERROR","Browserstart fehlgeschlagen");}
    }
    private boolean valid(WebExtension.Port p){return p.sender.session==session&&p.sender.isTopLevel()&&OriginPolicy.chatPage(p.sender.url);}
    private void send(String action){
        if(port==null||!valid(port))return;
        try{JSONObject msg=new JSONObject();msg.put("action",action);port.postMessage(msg);}catch(Exception ignored){}
    }
    private void accept(JSONObject msg){
        if(!foreground||!"snapshot".equals(msg.optString("kind")))return;
        snapshotAt=SystemClock.elapsedRealtime();
        voiceReady=targetReady()&&msg.optBoolean(dotMode?"dotReady":"voiceReady");
        voiceOpen=targetReady()&&msg.optBoolean(dotMode?"dotOpen":"voiceOpen");
        pageContent=msg.optBoolean("content");
        if(pendingStart&&msg.optBoolean("login")&&!voiceReady){
            pendingStart=false;showBrowser();render("IDLE","Bitte anmelden");report("Anmeldung erforderlich");return;
        }
        if(dotMode&&micArmed&&!requested&&voiceOpen){requested=true;started=SystemClock.elapsedRealtime();showOrb();}
        tryPendingStart();
        if(msg.optBoolean("ready")&&loaded){
            if(!pageContent)blanks++;else blanks=0;
            if(blanks>=3)report("Inhalt fehlt · JS-Fehler "+Math.max(0,Math.min(999,msg.optInt("errors")))+" · Breite "+Math.max(0,Math.min(4096,msg.optInt("width"))));
            else if(pageContent&&!requested)report(voiceReady?(dotMode?"Dot-Anruftaste erkannt":"Voice-Schaltfläche verfügbar"):dotMode?"Dot-Anruftasten: "+Math.max(0,Math.min(9,msg.optInt("dotStartCount"))):"Webinhalt vorhanden");
        }
        if(!requested)return;
        if("CONTROL_MISSING".equals(msg.optString("result"))||"WRONG_PAGE".equals(msg.optString("result"))){
            render("ERROR","Anruftaste nicht gefunden · Web prüfen");report("Startsteuerung nicht erkannt");return;
        }
        if(voiceOpen&&msg.optBoolean("connected")){
            render("CONNECTED",dotMode?"Dot verbunden · Antippen: Ende":"WebRTC verbunden");report("Anruf-Oberfläche und WebRTC aktiv");
        }else if(dotMode&&voiceOpen&&msg.optBoolean("dotTimer")&&!msg.optBoolean("failed")){
            render("CONNECTED","Anruf läuft · Audio unbestätigt");report("Anrufdauer läuft – Audio unbestätigt");
        }else if(msg.optBoolean("failed")){
            render("ERROR","WebRTC-Verbindung gestört");report("WebRTC fehlgeschlagen – Web öffnen");
        }else if(voiceOpen){
            render("CONNECTING",dotMode?"Dot-Anruf geöffnet":"Voice geöffnet · Verbindung prüfen");report("Anruf geöffnet – Audio unbestätigt");
        }else if(SystemClock.elapsedRealtime()-started>12000){
            render("ERROR","Voice nicht bestätigt · Web öffnen");report("Kein bestätigter Voice-Start");
        }else{
            render("CONNECTING","Verbindung wird aufgebaut");report("Voice angefordert");
        }
    }
    private void failed(GeckoSession source){if(source!=session)return;close();render("ERROR","Browser gestoppt");report("Browser gestoppt – neu laden");}
    private void close(){
        generation++;opening=false;handler.removeCallbacksAndMessages(null);requested=false;micArmed=false;startAfterPermission=false;pendingStart=false;
        voiceReady=false;voiceOpen=false;loaded=false;pageContent=false;snapshotAt=0;blanks=0;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        port=null;GeckoSession old=session;session=null;canGoBack=false;
        if(old!=null){try{web.releaseSession();}catch(RuntimeException ignored){}if(old.isOpen()){old.setActive(false);old.close();}}
    }
    private void navigate(String uri,boolean desktopMode,boolean compactMode){
        if(!foreground||!OriginPolicy.navigation(uri))return;
        destination=uri;boolean reopen=micArmed||requested||opening||desktop!=desktopMode||compact!=compactMode;
        desktop=desktopMode;compact=compactMode;
        if(reopen)close();
        if(session==null)open();else{voiceReady=false;voiceOpen=false;loaded=false;session.loadUri(uri);}
    }
    private void menu(View anchor){
        PopupMenu p=new PopupMenu(this,anchor);
        p.getMenu().add(0,1,0,"Desktop kompakt");
        p.getMenu().add(0,2,1,"Desktop breit");
        p.getMenu().add(0,3,2,"Mobile Website");
        p.getMenu().add(0,4,3,micArmed?"Mikrofon aus":"Mikrofon erlauben");
        p.getMenu().add(0,5,4,"Browser anzeigen");
        p.getMenu().add(0,6,5,"Neu laden");
        p.getMenu().add(0,7,6,"Anmelden");
        p.getMenu().add(0,8,7,"Dot-Link einrichten");
        p.getMenu().add(0,9,8,"Aktuellen Dot speichern");
        p.setOnMenuItemClickListener(item->{
            switch(item.getItemId()){
                case 1:navigate(dotMode?dotDestination():CHAT,true,true);showBrowser();return true;
                case 2:navigate(dotMode?dotDestination():CHAT,true,false);showBrowser();return true;
                case 3:navigate(dotMode?dotDestination():CHAT,false,true);showBrowser();return true;
                case 4:if(micArmed)endVoice();else manualMic();return true;
                case 5:openWeb();return true;
                case 6:navigate(dotMode?dotDestination():CHAT,desktop,compact);showBrowser();return true;
                case 7:navigate(LOGIN,desktop,compact);showBrowser();return true;
                case 8:configureDot();return true;
                case 9:saveDot(current);return true;
                default:return false;
            }
        });p.show();
    }
    private void manualMic(){
        startAfterPermission=false;showBrowser();
        if(session==null||!OriginPolicy.chatPage(current)){report("Erst ChatGPT öffnen");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
        else armMic();
    }
    private void armMic(){
        boolean auto=startAfterPermission;startAfterPermission=false;
        if(!foreground||session==null||!OriginPolicy.chatPage(current))return;
        if(auto&&(!targetReady()||!voiceReady||port==null||SystemClock.elapsedRealtime()-snapshotAt>4000)){render("ERROR","Anruftaste nicht verfügbar");report("Anruftaste nicht verfügbar");return;}
        micArmed=true;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        requested=auto;started=SystemClock.elapsedRealtime();
        if(auto){
            render("CONNECTING",dotMode?"Dot wird angerufen":"Voice wird angefordert");send(dotMode?"dotStart":"start");
            int attempt=generation;
            handler.postDelayed(()->{if(attempt==generation&&requested&&!phase.equals("CONNECTED")){render("ERROR","Voice nicht bestätigt · Web öffnen");report("Keine bestätigte Sprachverbindung");}},15000);
        }else report("Mikrofon bereit – Voice auf Webseite starten");
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] grants){
        super.onRequestPermissionsResult(code,names,grants);
        if(code==REQUEST_MIC){if(grants.length==1&&grants[0]==PackageManager.PERMISSION_GRANTED)armMic();
            else{startAfterPermission=false;render("ERROR","Mikrofon nicht erlaubt");report("Mikrofon verweigert");}}
    }
    private void endVoice(){
        if(requested||micArmed)send(dotMode?"dotEnd":"end");
        close();destination=dotMode?dotDestination():CHAT;
        if(!dotMode)open();
        render("IDLE",idleHint());report("Mikrofon aus");
    }
    private boolean capture(GeckoSession source,String uri){return source==session&&(!dotMode||OriginPolicy.sameDot(current,dotLink))&&OriginPolicy.capture(uri,current,foreground,micArmed,checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED);}
    private final GeckoSession.NavigationDelegate navigation=new GeckoSession.NavigationDelegate(){
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession source,LoadRequest request){
            if(source!=session||!OriginPolicy.navigation(request.uri)){if(source==session)report("Navigation blockiert");return GeckoResult.fromValue(AllowOrDeny.DENY);}
            if(request.target==TARGET_WINDOW_NEW){web.post(()->{if(source==session)navigate(request.uri,desktop,compact);});return GeckoResult.fromValue(AllowOrDeny.DENY);}
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
        @Override public void onLocationChange(GeckoSession source,String url,List<GeckoSession.PermissionDelegate.ContentPermission> permissions,Boolean gesture){
            if(source!=session)return;current=url==null?"":url;
            if(!OriginPolicy.chatPage(current)){
                pendingStart=false;showBrowser();
                if(micArmed||requested){String next=current;close();if(OriginPolicy.navigation(next)){destination=next;web.post(()->open());}}
            }else if(dotMode&&(micArmed||requested)&&!OriginPolicy.sameDot(current,dotLink)){
                close();destination=dotDestination();render("ERROR","Dot-Seite gewechselt");report("Mikrofon beendet");
            }
            report(OriginPolicy.navigation(current)?OriginPolicy.host(current):"Unbekannte Adresse");
        }
        @Override public void onCanGoBack(GeckoSession source,boolean value){if(source==session)canGoBack=value;}
        @Override public GeckoResult<String> onLoadError(GeckoSession source,String uri,WebRequestError error){
            if(source==session){report("Ladefehler – WLAN prüfen");render("ERROR","Ladefehler · Web öffnen");}return null;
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
        if(requested||micArmed||pendingStart||startAfterPermission){endVoice();showOrb();}
        else if(orbScreen.getVisibility()!=View.VISIBLE)showOrb();
        else super.onBackPressed();
    }
}
