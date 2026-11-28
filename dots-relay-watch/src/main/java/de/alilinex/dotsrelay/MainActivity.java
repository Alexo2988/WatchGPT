package de.alilinex.dotsrelay;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int BG=0xff061f22,IVORY=0xfff7f5ef,TEAL=0xff83a2a3,COPPER=0xffc47a4b;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build();
    private TextView status;private Button call,end;private Orb orb;
    private boolean paired,pairing,permissionPending,startPending;
    private String previousText="",previousPhase="";
    private final Runnable tick=new Runnable(){@Override public void run(){update();main.postDelayed(this,300);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER);root.setBackgroundColor(BG);
        root.setPadding(dp(13),dp(6),dp(13),dp(20));
        Button menu=button("⋮",0xff102529,IVORY);menu.setTextSize(20);menu.setContentDescription("Einstellungen");
        root.addView(menu,new LinearLayout.LayoutParams(dp(42),dp(35)));
        orb=new Orb(this);root.addView(orb,new LinearLayout.LayoutParams(-1,0,1));
        status=new TextView(this);status.setTextColor(IVORY);status.setTextSize(11);status.setGravity(Gravity.CENTER);status.setMaxLines(3);
        root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);controls.setPadding(0,dp(4),0,0);
        call=button("Anrufen",TEAL,BG);end=button("Auflegen",0xffba484e,IVORY);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(40),1);l.setMarginEnd(dp(3));controls.addView(call,l);
        LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(0,dp(40),1);r.setMarginStart(dp(3));controls.addView(end,r);
        root.addView(controls,new LinearLayout.LayoutParams(Math.min(dp(166),Math.round(getResources().getDisplayMetrics().widthPixels*.79f)),-2));
        setContentView(root);menu.setOnClickListener(v->menu(v));
        call.setOnClickListener(v->requestCall());end.setOnClickListener(v->startService(new Intent(this,RelayService.class).setAction(RelayService.END)));
        paired=PairStore.load(this)!=null;update();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String text,int bg,int color){
        Button b=new Button(this);b.setText(text);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(color);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(2),0,dp(2),0);
        GradientDrawable s=new GradientDrawable();s.setCornerRadius(dp(40));s.setColor(bg);b.setBackground(s);b.setStateListAnimator(null);return b;
    }
    @Override protected void onResume(){super.onResume();paired=PairStore.load(this)!=null;main.removeCallbacks(tick);tick.run();}
    @Override protected void onPause(){main.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){main.removeCallbacks(tick);http.dispatcher().cancelAll();super.onDestroy();}
    private void update(){
        RelayService.Snapshot s=RelayService.snapshot();
        if(s.busy)startPending=false;
        String t=pairing?"Kopplung läuft …":!paired&&!s.busy?"Mit VPS koppeln":s.text;
        if(!t.equals(previousText)){previousText=t;status.setText(t);}
        if(!s.phase.equals(previousPhase)){previousPhase=s.phase;orb.state(s.phase);}
        call.setEnabled(!s.busy&&!permissionPending&&!startPending&&!pairing);call.setAlpha(call.isEnabled()?1f:.38f);
        end.setEnabled(s.busy);end.setAlpha(end.isEnabled()?1f:.38f);
    }
    private void requestCall(){
        if(RelayService.snapshot().busy||pairing||permissionPending||startPending)return;
        if(!paired){pairDialog();return;}
        ArrayList<String> needs=new ArrayList<>();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needs.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)needs.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!needs.isEmpty()){permissionPending=true;requestPermissions(needs.toArray(new String[0]),51);update();return;}
        beginCall();
    }
    private void beginCall(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!RelayService.canNotify(this)){
            RelayService.idle("Mikrofon / Meldungen erlauben");update();return;
        }
        startPending=true;
        try{startForegroundService(new Intent(this,RelayService.class).setAction(RelayService.START));}
        catch(RuntimeException e){startPending=false;RelayService.idle("Anrufdienst nicht verfügbar");}
        main.postDelayed(()->{startPending=false;update();},3000);update();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==51){permissionPending=false;
            if(hasWindowFocus())beginCall();else {RelayService.idle("Bitte erneut anrufen");update();}
        }
    }
    private void menu(View v){
        boolean idle=!RelayService.snapshot().busy&&!startPending&&!pairing;
        PopupMenu m=new PopupMenu(this,v);
        m.getMenu().add(0,1,0,"VPS koppeln").setEnabled(idle);
        m.getMenu().add(0,2,1,"Relay prüfen").setEnabled(idle&&paired);
        m.getMenu().add(0,3,2,"Kopplung löschen").setEnabled(idle&&paired);
        m.getMenu().add(0,4,3,"App-Berechtigungen");
        m.getMenu().add(0,5,4,"ChatGPT Dots · Relay 0.1.0").setEnabled(false);
        m.setOnMenuItemClickListener(i->{
            switch(i.getItemId()){
                case 1:pairDialog();return true;
                case 2:checkRelay();return true;
                case 3:new AlertDialog.Builder(this).setTitle("Kopplung löschen?").setMessage("Das Token auf der Uhr wird entfernt. Auf dem VPS kann es zusätzlich widerrufen werden.")
                    .setPositiveButton("Löschen",(d,w)->{PairStore.clear(this);paired=false;RelayService.idle("Mit VPS koppeln");update();}).setNegativeButton("Abbrechen",null).show();return true;
                case 4:startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));return true;
                default:return false;
            }
        });m.show();
    }
    private void pairDialog(){
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(dp(14),0,dp(14),0);
        EditText url=new EditText(this);url.setTextSize(13);url.setSingleLine(true);url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://dots-relay.…");String saved=PairStore.savedBase(this);url.setText(saved);
        EditText code=new EditText(this);code.setTextSize(15);code.setSingleLine(true);code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});code.setHint("8-stelliger Code");
        fields.addView(url);fields.addView(code);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("VPS koppeln").setView(fields)
            .setPositiveButton("Koppeln",null).setNegativeButton("Abbruch",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String base=RelayProtocol.base(url.getText().toString()),pin=code.getText().toString().trim();
            if(base.isEmpty()){url.setError("Gültige HTTPS-Adresse");return;}
            if(!RelayProtocol.code(pin)){code.setError("8 Ziffern");return;}
            d.dismiss();doPair(base,pin);
        }));d.show();
    }
    private void doPair(String base,String code){
        pairing=true;update();
        Request request=new Request.Builder().url(base+"/v1/pair").post(RequestBody.create("{\"code\":\""+code+"\"}",MediaType.get("application/json"))).build();
        http.newCall(request).enqueue(new Callback(){
            @Override public void onFailure(Call c,IOException e){pairResult(false,"HTTPS-Relay nicht erreichbar");}
            @Override public void onResponse(Call c,Response r){
                try(Response response=r){
                    if(!r.isSuccessful()||r.body()==null){pairResult(false,"Code ungültig / abgelaufen");return;}
                    JSONObject obj=new JSONObject(r.body().string());
                    boolean ok=obj.optInt("protocol")==1&&PairStore.save(MainActivity.this,base,obj.optString("token"));
                    pairResult(ok,ok?"Gekoppelt – bereit":"Kopplung fehlgeschlagen");
                }catch(Exception e){pairResult(false,"Kopplung fehlgeschlagen");}
            }
        });
    }
    private void pairResult(boolean ok,String message){
        main.post(()->{if(isDestroyed())return;pairing=false;paired=PairStore.load(this)!=null;RelayService.idle(message);update();Toast.makeText(this,message,Toast.LENGTH_SHORT).show();});
    }
    private void checkRelay(){
        PairStore.Config config=PairStore.load(this);if(config==null)return;
        Request req=new Request.Builder().url(config.base+"/v1/status").header("Authorization","Bearer "+config.token).build();
        http.newCall(req).enqueue(new Callback(){
            @Override public void onFailure(Call c,IOException e){pairResult(false,"Relay nicht erreichbar");}
            @Override public void onResponse(Call c,Response r){
                try(Response response=r){
                    if(!r.isSuccessful()||r.body()==null){pairResult(false,"Kopplung prüfen");return;}
                    String s=new JSONObject(r.body().string()).optString("state");
                    pairResult(true,"ready".equals(s)?"Dot am VPS bereit":"busy".equals(s)?"Relay beschäftigt":"Dot am VPS öffnen / anmelden");
                }catch(Exception e){pairResult(false,"Relay prüfen");}
            }
        });
    }
    @Override public void onBackPressed(){if(RelayService.snapshot().busy)moveTaskToBack(true);else super.onBackPressed();}
    static final class Orb extends View {
        private final Paint p=new Paint(3);private String phase="IDLE";
        Orb(Context c){super(c);setContentDescription("Dot-Anrufstatus");}
        void state(String s){phase=s;invalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*.73f;if(r<=0)return;
            float t=SystemClock.uptimeMillis()%120000/1000f;
            boolean busy=phase.equals("CONNECTING"),active=phase.equals("ACTIVE");
            int edge=phase.equals("ERROR")?0xffba484e:active?COPPER:TEAL;
            p.setShader(new RadialGradient(x-r*.28f,y-r*.35f,r*1.6f,new int[]{IVORY,TEAL,0xff23545a},null,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r,p);p.setShader(null);p.setColor(edge);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,r*.05f));
            float rr=r*1.08f;
            if(busy)c.drawArc(x-rr,y-rr,x+rr,y+rr,t*125%360,110,false,p);
            else c.drawCircle(x,y,rr,p);
            p.setStyle(Paint.Style.FILL);if(busy&&isShown())postInvalidateDelayed(80);
        }
    }
}
