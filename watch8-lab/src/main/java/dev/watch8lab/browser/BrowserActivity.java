package dev.watch8lab.browser;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import org.mozilla.geckoview.GeckoView;

/** Thin foreground UI. The controller and service, not the Activity, own the call. */
public final class BrowserActivity extends Activity implements DotCallController.Ui {
    private static final int ASK_PERMISSIONS=71, PAPER=0xfffafaf9, INK=0xff202124;
    private DotCallController controller;
    private FrameLayout root;
    private LinearLayout orbScreen;
    private GeckoView web;
    private FrameLayout browserHolder;
    private StartupRecovery recovery;
    private String previousCrash="";
    private boolean initialScheduled;
    private VoiceOrb orb;
    private TextView hint,status;
    private Button call,end;
    private boolean resumed,firstLaunch,widgetPending,showOnly,permissionPending,permissionResult,manualPermission;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        recovery=new StartupRecovery(this);
        previousCrash=recovery.previousCrash();
        recovery.stage("native-ui");
        controller=DotCallController.get(this);
        firstLaunch=saved==null;
        widgetPending=DotWidgetProvider.ACTION_CALL.equals(getIntent().getAction());
        showOnly=DotCallService.SHOW.equals(getIntent().getAction());
        clearEntryIntent();
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarContrastEnforced(false);
        root=new FrameLayout(this);root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int keyboard=insets.getInsets(WindowInsets.Type.ime()).bottom;
            v.setPadding(safe.left,safe.top,safe.right,Math.max(safe.bottom,keyboard));return insets;
        });
        LinearLayout browser=new LinearLayout(this);browser.setOrientation(LinearLayout.VERTICAL);browser.setBackgroundColor(PAPER);
        root.addView(browser,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);nav.setPadding(dp(16),dp(10),dp(16),dp(6));
        Button back=button("Zur Kugel",0xffeeeeec,INK),webMenu=menuButton();
        nav.addView(back,new LinearLayout.LayoutParams(-2,dp(52)));nav.addView(webMenu,new LinearLayout.LayoutParams(dp(54),dp(54)));
        browser.addView(nav);
        browserHolder=new FrameLayout(this);browser.addView(browserHolder,new LinearLayout.LayoutParams(-1,0,1));
        status=label("",12,0xff65666b);status.setPadding(dp(16),dp(8),dp(16),dp(12));browser.addView(status);

        orbScreen=new LinearLayout(this);orbScreen.setOrientation(LinearLayout.VERTICAL);orbScreen.setGravity(Gravity.CENTER);
        orbScreen.setBackgroundColor(PAPER);orbScreen.setClickable(true);orbScreen.setPadding(dp(24),dp(16),dp(24),dp(24));
        root.addView(orbScreen,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout top=new FrameLayout(this);Button menu=menuButton();
        top.addView(menu,new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.END|Gravity.CENTER_VERTICAL));
        orbScreen.addView(top,new LinearLayout.LayoutParams(-1,dp(58)));
        orb=new VoiceOrb(this);orbScreen.addView(orb,new LinearLayout.LayoutParams(-1,0,1));
        hint=label("",18,INK);hint.setMinHeight(dp(54));hint.setPadding(dp(8),dp(4),dp(8),dp(12));
        orbScreen.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);
        call=button("Anrufen",0xff202124,Color.WHITE);end=button("Auflegen",0xffd83740,Color.WHITE);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,dp(62),1);left.setMarginEnd(dp(7));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(62),1);right.setMarginStart(dp(7));
        controls.addView(call,left);controls.addView(end,right);orbScreen.addView(controls,new LinearLayout.LayoutParams(-1,dp(70)));
        setContentView(root);
        // DecorView and its insets controller must exist before configuring system bars.
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){
                applySystemBarAppearance(v);
                v.requestApplyInsets();
            }
            @Override public void onViewDetachedFromWindow(View v){}
        });
        if(root.isAttachedToWindow())applySystemBarAppearance(root);
        root.requestApplyInsets();
        back.setOnClickListener(v->controller.backFromWeb());
        webMenu.setOnClickListener(this::menu);menu.setOnClickListener(this::menu);
        call.setOnClickListener(v->requestStart(false));end.setOnClickListener(v->controller.hangUp());
        orb.setClickable(false);orb.setFocusable(false);
        display("IDLE","Bereit","",false,false,false,controller.autoCall());
        recovery.stage("ui-ready");
    }
    private void applySystemBarAppearance(View view){
        WindowInsetsController system=view.getWindowInsetsController();
        if(system!=null){
            int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            system.setSystemBarsAppearance(light,light);
        }
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String text,int bg,int color){
        Button b=new Button(this);b.setText(text);b.setTextSize(15);b.setAllCaps(false);b.setTextColor(color);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(10),0,dp(10),0);b.setElevation(0);
        GradientDrawable shape=new GradientDrawable();shape.setColor(bg);shape.setCornerRadius(dp(32));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000),shape,null));
        b.setStateListAnimator(null);return b;
    }
    private Button menuButton(){Button b=button("⋮",0xffefefed,INK);b.setTextSize(26);b.setContentDescription("Einstellungen");return b;}
    private TextView label(String t,int size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        v.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));return v;
    }
    @Override public void display(String phase,String text,String detail,boolean browser,boolean busy,boolean ending,boolean auto){
        if(orb==null)return;
        orbScreen.setVisibility(browser?View.GONE:View.VISIBLE);
        if(!browser)orbScreen.bringToFront();
        hint.setText(text);status.setText(detail);orb.state(phase,true);
        call.setEnabled(!busy&&!permissionPending);call.setAlpha(call.isEnabled()?1f:.28f);
        end.setEnabled(busy&&!ending);end.setAlpha(end.isEnabled()?1f:.28f);
        if(busy)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override public GeckoView browserView(){
        if(web==null){
            recovery.stage("gecko-view");
            GeckoView created=new GeckoView(this);created.setBackgroundColor(PAPER);
            browserHolder.addView(created,new FrameLayout.LayoutParams(-1,-1));web=created;
        }
        return web;
    }
    @Override protected void onStart(){super.onStart();controller.attach(this,web);}
    @Override protected void onResume(){
        super.onResume();resumed=true;controller.setResumed(this,true);
        if(permissionResult){
            permissionResult=false;permissionPending=false;firstLaunch=false;
            if(granted())controller.startCall(manualPermission);else denied();
        }else if(widgetPending){
            widgetPending=false;firstLaunch=false;
            if(controller.busy())controller.showOrb();else requestStart(false);
        }else if(firstLaunch&&!initialScheduled){
            initialScheduled=true;
            root.postDelayed(()->{
                initialScheduled=false;
                if(!resumed||!firstLaunch||isFinishing()||isDestroyed())return;
                firstLaunch=false;
                if(controller.busy()||showOnly){controller.showOrb();return;}
                if(!previousCrash.isEmpty()){
                    controller.permissionDenied("Letzter Start abgebrochen · erneut anrufen");
                    Toast.makeText(this,"Sicherer Start. Details unter ⋮ → Startdiagnose.",Toast.LENGTH_LONG).show();
                    return;
                }
                recovery.stage("auto-launch");
                controller.launch(controller.autoCall());
            },400);
        }
    }
    @Override protected void onPause(){resumed=false;controller.setResumed(this,false);super.onPause();}
    @Override protected void onStop(){controller.detach(this);super.onStop();}
    @Override protected void onDestroy(){controller.detach(this);super.onDestroy();}
    private void clearEntryIntent(){setIntent(new Intent(this,BrowserActivity.class));}
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(DotCallService.SHOW.equals(intent.getAction())){showOnly=true;firstLaunch=false;controller.showOrb();}
        else if(DotWidgetProvider.ACTION_CALL.equals(intent.getAction())){
            firstLaunch=false;
            if(controller.busy())controller.showOrb();
            else if(resumed)requestStart(false);else widgetPending=true;
        }
        clearEntryIntent();
    }
    private boolean granted(){
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&DotCallService.canNotify(this);
    }
    @Override public void requestStart(boolean manual){
        if(!resumed||controller.busy()||permissionPending)return;
        if(controller.dotLink().isEmpty()){controller.login(true);return;}
        if(granted()){recovery.stage("call-start");controller.startCall(manual);return;}
        ArrayList<String> needs=new ArrayList<>();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needs.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            needs.add(Manifest.permission.POST_NOTIFICATIONS);
        if(needs.isEmpty()){denied();return;}
        manualPermission=manual;permissionPending=true;call.setEnabled(false);call.setAlpha(.28f);
        requestPermissions(needs.toArray(new String[0]),ASK_PERMISSIONS);
    }
    private void denied(){permissionPending=false;controller.permissionDenied("Mikrofon und Anrufbenachrichtigungen erlauben · ⋮");}
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code!=ASK_PERMISSIONS)return;
        if(!resumed){permissionResult=true;return;}
        permissionPending=false;
        if(granted())controller.startCall(manualPermission);else denied();
    }
    private void configureDot(){
        EditText field=new EditText(this);field.setSingleLine(true);field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(controller.dotLink());field.setHint("https://chatgpt.com/dots/…");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Persönlicher Dot-Link").setView(field)
            .setPositiveButton("Speichern",null).setNegativeButton("Abbrechen",null)
            .setNeutralButton("Im Web wählen",(d,w)->controller.chooseDot()).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String valid=OriginPolicy.dotUrl(field.getText().toString().trim());
            if(valid.isEmpty()){field.setError("Gültigen Dot-Link eingeben");return;}
            dialog.dismiss();controller.saveDot(valid);
        }));dialog.show();
    }
    private void menu(View anchor){
        PopupMenu m=new PopupMenu(this,anchor);boolean idle=!controller.busy();
        m.getMenu().add(0,1,0,"ChatGPT anmelden").setEnabled(idle);
        m.getMenu().add(0,2,1,"Dot-Link einrichten").setEnabled(idle);
        m.getMenu().add(0,3,2,"Auto-Anruf").setCheckable(true).setChecked(controller.autoCall());
        m.getMenu().add(0,4,3,"Widget zum Startbildschirm");
        m.getMenu().add(0,5,4,"Browser / Diagnose");
        m.getMenu().add(0,6,5,"Anrufbenachrichtigungen");
        m.getMenu().add(0,7,6,"App-Berechtigungen");
        if(controller.browserVisible()){
            if(!controller.currentDot().isEmpty())m.getMenu().add(0,8,7,"Aktuellen Dot speichern").setEnabled(idle);
            m.getMenu().add(0,9,8,"Mikrofon für manuellen Test").setEnabled(idle);
            m.getMenu().add(0,10,9,"Desktop breit").setEnabled(idle);
            m.getMenu().add(0,11,10,"Desktop kompakt").setEnabled(idle);
            m.getMenu().add(0,12,11,"Mobile Website").setEnabled(idle);
        }
        m.getMenu().add(0,14,12,"Startdiagnose");
        m.getMenu().add(0,13,13,"Info · 0.6.2").setEnabled(false);
        m.setOnMenuItemClickListener(item->{
            switch(item.getItemId()){
                case 1:controller.login(controller.autoCall());return true;
                case 2:if(!controller.busy())configureDot();return true;
                case 3:controller.toggleAutoCall();return true;
                case 4:pinWidget();return true;
                case 5:controller.showBrowser();return true;
                case 6:startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,DotCallService.CHANNEL));return true;
                case 7:startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));return true;
                case 8:controller.saveDot(controller.currentDot());return true;
                case 9:requestStart(true);return true;
                case 10:controller.browserMode(true,false);return true;
                case 11:controller.browserMode(true,true);return true;
                case 12:controller.browserMode(false,true);return true;
                case 14:new AlertDialog.Builder(this).setTitle("Startdiagnose").setMessage(recovery.summary(previousCrash)).setPositiveButton("OK",null).show();return true;
                default:return false;
            }
        });m.show();
    }
    private void pinWidget(){
        AppWidgetManager manager=AppWidgetManager.getInstance(this);
        if(manager.isRequestPinAppWidgetSupported()&&manager.requestPinAppWidget(new ComponentName(this,DotWidgetProvider.class),null,null))return;
        Toast.makeText(this,"Startbildschirm lange drücken → Widgets → Dots Lab",Toast.LENGTH_LONG).show();
    }
    @Override public void onBackPressed(){
        if(controller.browserVisible())controller.backFromWeb();
        else if(controller.busy())moveTaskToBack(true);
        else super.onBackPressed();
    }
}
