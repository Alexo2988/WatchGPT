package dev.watch8lab.browser;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Independent procedural color fields; animated by state, not synthetic speech amplitudes. */
final class VoiceOrb extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
    private final Path clip=new Path();
    private String phase="IDLE";
    private static final int[] COLORS={0xffc0ddff,0xff8caaf8,0xffd8b8fb,0xfff7c7d7,0xffb3e8e5,0xffffe0b7};
    VoiceOrb(Context c){
        super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setClickable(false);setFocusable(false);
        setContentDescription("Animierte Dot-Kugel – Anrufstatus");
    }
    void state(String p,boolean ignored){if(!phase.equals(p)){phase=p;invalidate();}}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float cx=getWidth()/2f,cy=getHeight()/2f,u=Math.min(cx,cy);
        if(u<=0)return;
        boolean active=phase.equals("CONNECTED"),waiting=phase.equals("CONNECTING"),error=phase.equals("ERROR");
        float t=SystemClock.uptimeMillis()/1000f;
        float speed=active?.74f:waiting?.56f:.27f;
        float angle=t*speed;
        float r=u*(.72f+(active?.024f:.012f)*(float)Math.sin(angle*2.7));
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(0xffecedf0);
        p.setShadowLayer(r*.15f,0,r*.075f,0x307b83a6);c.drawCircle(cx,cy,r,p);p.clearShadowLayer();
        clip.reset();clip.addCircle(cx,cy,r,Path.Direction.CW);
        c.save();c.clipPath(clip);
        p.setShader(new RadialGradient(cx-r*.35f,cy-r*.4f,r*2.2f,
            new int[]{0xfffefefe,0xffe7e7fa,0xffa4b7ed},new float[]{0f,.45f,1f},Shader.TileMode.CLAMP));
        c.drawCircle(cx,cy,r,p);
        for(int i=0;i<COLORS.length;i++){
            float a=angle+i*1.0472f;
            float x=cx+(float)Math.cos(a*(1f+i*.055f))*r*.74f;
            float y=cy+(float)Math.sin(a*.84f+i*.65f)*r*.69f;
            int color=COLORS[i],transparent=color&0x00ffffff;
            p.setShader(new RadialGradient(x,y,r*(.83f+.18f*(float)Math.sin(a*.7f)),
                new int[]{color,(color&0x00ffffff)|0x95000000,transparent},new float[]{0f,.42f,1f},Shader.TileMode.CLAMP));
            c.drawRect(cx-r,cy-r,cx+r,cy+r,p);
        }
        p.setShader(new RadialGradient(cx-r*.3f,cy-r*.46f,r*1.2f,
            new int[]{0x9cffffff,0x20ffffff,0x00000000},new float[]{0f,.5f,1f},Shader.TileMode.CLAMP));
        c.drawCircle(cx,cy,r,p);c.restore();
        p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.5f,u*.009f));
        p.setColor(0x55ffffff);c.drawCircle(cx,cy,r,p);
        if(waiting||active||error){
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(Math.max(2f,u*.016f));
            float rr=r+u*.049f;
            p.setColor(error?0xffd97f86:active?0xff80b5b0:0xff9ca7eb);
            if(waiting)c.drawArc(cx-rr,cy-rr,cx+rr,cy+rr,t*125f%360f,102,false,p);
            else c.drawCircle(cx,cy,rr,p);
            p.setStrokeCap(Paint.Cap.BUTT);
        }
        p.setStyle(Paint.Style.FILL);
        if(isShown())postInvalidateDelayed(active||waiting?33:70);
    }
}
