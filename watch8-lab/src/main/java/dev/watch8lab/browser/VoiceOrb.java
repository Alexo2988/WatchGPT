package dev.watch8lab.browser;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class VoiceOrb extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String phase = "IDLE";
    private boolean dot;

    VoiceOrb(Context context) {
        super(context);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Sprachassistent starten oder beenden");
    }

    void state(String value, boolean dotMode) {
        if (!phase.equals(value) || dot != dotMode) {
            phase = value; dot = dotMode; invalidate();
        }
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float unit = Math.min(cx, cy);
        if (unit <= 0) return;
        float t = (SystemClock.uptimeMillis() % 6000L) / 6000f * (float)(Math.PI * 2);
        boolean active = phase.equals("CONNECTED"), waiting = phase.equals("CONNECTING");
        float pulse = active ? .055f : waiting ? .035f : .012f;
        float r = unit * (.75f + pulse * (float)Math.sin(t * (active ? 3 : 1)));
        int light = dot ? 0xffffe8be : 0xffe6f8ff;
        int middle = dot ? 0xffcf946a : 0xff75b9ff;
        int dark = dot ? 0xff633633 : 0xff21386e;
        p.setShader(new RadialGradient(cx-r*.24f, cy-r*.27f, r*1.35f,
            new int[]{light,middle,dark},new float[]{0f,.42f,1f},Shader.TileMode.CLAMP));
        c.drawCircle(cx,cy,r,p);
        p.setShader(null);
        for(int i=0;i<3;i++) {
            float a = t + i * 2.0944f;
            float x=cx+(float)Math.cos(a)*r*.35f, y=cy+(float)Math.sin(a)*r*.29f;
            p.setShader(new RadialGradient(x,y,r*.54f,new int[]{dot?0x66fff1c8:0x66effbff,0x00000000},null,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r*.54f,p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2,unit*.025f));
        p.setColor(waiting?0xff94bfff:active?0xffb0e2d4:phase.equals("ERROR")?0xffd69a72:0x445fa6dc);
        if(waiting) c.drawArc(cx-r-8,cy-r-8,cx+r+8,cy+r+8,t*57.2958f,95,false,p);
        else c.drawCircle(cx,cy,r+6,p);
        p.setStyle(Paint.Style.FILL);
        if(isShown()) postInvalidateDelayed(waiting||active?33:100);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
