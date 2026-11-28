package dev.watch8lab.samsung;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;

/** Direct, explicit HTTPS handoff to the installed Samsung Internet watch browser.
 * No browser engine, network permission, account token, or simulated call state.
 */
public final class SamsungDotActivity extends Activity {
    private static final String SAMSUNG="com.sec.android.app.sbrowser";
    private static final int PAPER=0xfffafaf9,INK=0xff202124;
    private SharedPreferences prefs;
    private LinearLayout content;
    private TextView status;
    private boolean autoPending,scheduled;
    private String fixedDot="";
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);prefs=getSharedPreferences("dot",MODE_PRIVATE);
        fixedDot=readFixedDot();
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setGravity(Gravity.CENTER);content.setBackgroundColor(PAPER);
        content.setOnApplyWindowInsetsListener((v,insets)->{
            Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(safe.left+dp(18),safe.top+dp(12),safe.right+dp(18),Math.max(safe.bottom,insets.getInsets(WindowInsets.Type.ime()).bottom)+dp(23));
            return insets;
        });
        Button menu=button("⋮",0xffeeeeec,INK);menu.setContentDescription("Einstellungen");menu.setTextSize(22);
        content.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(40)));menu.setOnClickListener(this::menu);
        ImageView orb=new ImageView(this);orb.setImageResource(R.drawable.ic_dot);orb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        orb.setContentDescription("Dot über Samsung Internet");content.addView(orb,new LinearLayout.LayoutParams(dp(66),0,1));
        status=new TextView(this);status.setTextColor(INK);status.setTextSize(12);status.setGravity(Gravity.CENTER);status.setMaxLines(2);
        content.addView(status,new LinearLayout.LayoutParams(-1,dp(28)));updateStatus();
        Button open=button("Dot öffnen",INK,Color.WHITE);content.addView(open,new LinearLayout.LayoutParams(dp(122),dp(48)));
        open.setOnClickListener(v->launchBrowser());
        setContentView(content);
        content.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){WindowInsetsController c=v.getWindowInsetsController();if(c!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;c.setSystemBarsAppearance(mask,mask);}v.requestApplyInsets();}
            @Override public void onViewDetachedFromWindow(View v){}
        });content.requestApplyInsets();
        autoPending=saved==null&&!savedDot().isEmpty()&&(!fixedDot.isEmpty()||prefs.getBoolean("autoOpen",true));
    }
    @Override protected void onResume(){super.onResume();scheduleAuto();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused)scheduleAuto();}
    private void scheduleAuto(){
        if(content==null||!autoPending||scheduled||!hasWindowFocus())return;
        scheduled=true;
        content.postDelayed(()->{
            scheduled=false;
            if(isFinishing()||isDestroyed()||!hasWindowFocus()||!autoPending)return;
            launchBrowser();
        },350);
    }
    private String readFixedDot(){
        // Optional per-user provisioning asset, added and signed locally, never in the public repository.
        try(java.io.InputStream in=getAssets().open("personal-dot.txt")){
            byte[] data=in.readNBytes(1024);
            return DotLink.canonical(new String(data,java.nio.charset.StandardCharsets.UTF_8));
        }catch(java.io.IOException|RuntimeException e){return "";}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String t,int bg,int color){
        Button b=new Button(this);b.setText(t);b.setTextSize(13);b.setAllCaps(false);b.setTextColor(color);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(4),0,dp(4),0);
        GradientDrawable shape=new GradientDrawable();shape.setColor(bg);shape.setCornerRadius(dp(30));b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000),shape,null));b.setStateListAnimator(null);return b;
    }
    private String savedDot(){return fixedDot.isEmpty()?DotLink.canonical(prefs.getString("dot","")):fixedDot;}
    private void updateStatus(){status.setText(savedDot().isEmpty()?"Dot auswählen":"Samsung Internet");}
    private void launchBrowser(){
        autoPending=false;
        String dot=savedDot();if(dot.isEmpty())dot=DotLink.HOME;
        Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(dot)).setPackage(SAMSUNG).addCategory(Intent.CATEGORY_BROWSABLE);
        try{startActivity(intent);finish();}
        catch(ActivityNotFoundException|SecurityException e){status.setText("Samsung Internet nicht verfügbar");new AlertDialog.Builder(this).setTitle("Browser nicht gefunden").setMessage("Installiere Samsung Internet für Wear OS auf der Uhr. Danach erneut öffnen.").setPositiveButton("OK",null).show();}
    }
    private void menu(View anchor){
        PopupMenu m=new PopupMenu(this,anchor);
        if(fixedDot.isEmpty()){
            m.getMenu().add(0,1,0,"Dot-Link einrichten");
            m.getMenu().add(0,2,1,"Auto-Öffnen").setCheckable(true).setChecked(prefs.getBoolean("autoOpen",true));
        }else m.getMenu().add(0,4,0,"Persönlichen Dot öffnen");
        m.getMenu().add(0,3,2,"Info");
        m.setOnMenuItemClickListener(item->{switch(item.getItemId()){
            case 4:launchBrowser();return true;
            case 1:configureDot();return true;
            case 2:prefs.edit().putBoolean("autoOpen",!prefs.getBoolean("autoOpen",true)).apply();return true;
            case 3:new AlertDialog.Builder(this).setTitle("Dots Samsung").setMessage("Öffnet den persönlichen Dot direkt in Samsung Internet. Nach einer erstmaligen Anmeldung ggf. Dots Samsung erneut öffnen. Anrufen und Auflegen erfolgen im Browser.").setPositiveButton("OK",null).show();return true;
            default:return false;
        }});m.show();
    }
    private void configureDot(){
        autoPending=false;
        EditText field=new EditText(this);field.setSingleLine(true);field.setTextSize(12);field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(savedDot());field.setHint("https://chatgpt.com/dots/…");
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Dot-Link").setView(field)
            .setPositiveButton("Speichern",null).setNeutralButton("Einfügen",null).setNegativeButton("Abbrechen",null).create();
        d.setOnShowListener(x->{
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                ClipboardManager cm=getSystemService(ClipboardManager.class);ClipData clip=cm==null?null:cm.getPrimaryClip();
                if(clip!=null&&clip.getItemCount()>0){String canonical=DotLink.canonical(clip.getItemAt(0).coerceToText(this).toString());if(!canonical.isEmpty())field.setText(canonical);else field.setError("Kein gültiger Dot-Link");}
            });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String raw=field.getText().toString().trim();String link=DotLink.canonical(raw);
                if(!raw.isEmpty()&&link.isEmpty()){field.setError("Gültiger persönlicher Dot-Link");return;}
                prefs.edit().putString("dot",link).apply();d.dismiss();updateStatus();
            });
        });d.show();
    }
}
