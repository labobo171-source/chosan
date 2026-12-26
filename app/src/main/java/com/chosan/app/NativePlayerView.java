package com.chosan.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * First native rendering layer for AYDIN.
 * It intentionally mirrors the existing dark/neon visual language.
 * Playback and library actions are supplied by the host Activity.
 */
public final class NativePlayerView extends View {
    public interface Actions {
        void onAction(String action);
    }
    public interface SeekActions { void onSeek(int positionMs); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Actions actions;
    private SeekActions seekActions;
    private boolean playing;
    private boolean favorite;
    private String trackTitle = "AYDIN Music Player";
    private String trackArtist = "آهنگی انتخاب نشده است";
    private int positionMs = 0;
    private int durationMs = 252000;
    private int[] spectrum = new int[12];
    private float density;
    private float downX, downY;

    private final int bg = Color.rgb(4, 7, 20);
    private final int cyan = Color.rgb(0, 229, 255);
    private final int blue = Color.rgb(41, 121, 255);
    private final int purple = Color.rgb(213, 0, 249);
    private final int white = Color.WHITE;

    public NativePlayerView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setFocusable(true);
    }

    public void setActions(Actions actions) { this.actions = actions; }
    public void setSeekActions(SeekActions actions) { this.seekActions = actions; }
    public void setPlaying(boolean value) { playing = value; invalidate(); }
    public void setTrack(String title, String artist, int duration) {
        trackTitle = title == null || title.trim().isEmpty() ? "بدون عنوان" : title;
        trackArtist = artist == null || artist.trim().isEmpty() ? "ناشناخته" : artist;
        durationMs = Math.max(0, duration); positionMs = 0; invalidate();
    }
    public void setProgress(int position, int duration) {
        positionMs = Math.max(0, position); if (duration > 0) durationMs = duration; invalidate();
    }
    public void setSpectrum(int[] values) {
        if (values != null) {
            int n = Math.min(spectrum.length, values.length);
            for (int i = 0; i < n; i++) spectrum[i] = Math.max(0, Math.min(100, values[i]));
            for (int i = n; i < spectrum.length; i++) spectrum[i] = 0;
            invalidate();
        }
    }
    public void setFavorite(boolean value) { favorite = value; invalidate(); }
    private String timeLabel(int ms) {
        int seconds = Math.max(0, ms / 1000);
        return String.format(java.util.Locale.US, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private float dp(float v) { return v * density; }
    private void fill(Canvas c, int color) { p.setStyle(Paint.Style.FILL); p.setShader(null); p.setColor(color); }
    private void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align align) {
        fill(c, color); p.setTextSize(dp(size)); p.setTypeface(bold ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL)); p.setTextAlign(align); c.drawText(s, x, y, p);
    }
    private void round(Canvas c, float l, float t, float r, float b, float radius, int color, int stroke, float sw) {
        rect.set(l,t,r,b); p.setShader(null); p.setColor(color); p.setStyle(Paint.Style.FILL); c.drawRoundRect(rect, radius, radius, p);
        if (stroke != 0) { p.setColor(stroke); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); c.drawRoundRect(rect, radius, radius, p); p.setStyle(Paint.Style.FILL); }
    }
    private void glowCircle(Canvas c, float x, float y, float radius, int color, float blur) {
        p.setShader(new RadialGradient(x,y,radius,new int[]{color, color & 0x00ffffff},null,Shader.TileMode.CLAMP));
        p.setShadowLayer(dp(blur),0,0,color); c.drawCircle(x,y,radius,p); p.clearShadowLayer(); p.setShader(null);
    }
    private void strokeCircle(Canvas c,float x,float y,float r,int color,float width) {
        p.setShader(null); p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(width)); c.drawCircle(x,y,r,p); p.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w=getWidth(), h=getHeight(), pad=dp(20);
        p.setShader(new LinearGradient(0,0,w,h,bg,Color.rgb(9,12,31),Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,w,h,p); p.setShader(null);
        glowCircle(canvas,dp(-35),h*.34f,dp(125),0x223b79ff,18);
        glowCircle(canvas,w+dp(35),h*.42f,dp(125),0x22d500f9,18);

        // Header: brand and matching glass pills.
        text(canvas,"♫",pad,dp(47),30,cyan,true,Paint.Align.LEFT);
        text(canvas,"AYDIN",pad+dp(36),dp(47),27,white,true,Paint.Align.LEFT);
        round(canvas,w-dp(145),dp(17),w-dp(54),dp(48),dp(18),0x99101a3e,0xff3769aa,dp(1));
        text(canvas,"Music Player",w-dp(99),dp(37),11,0xffdcecff,true,Paint.Align.CENTER);
        strokeCircle(canvas,w-dp(29),dp(32),dp(13),0xff4777bb,1);
        text(canvas,"⚙",w-dp(29),dp(37),15,white,true,Paint.Align.CENTER);

        // Dual equalizers and central album art/progress ring.
        float centerX=w/2f, centerY=h*.385f;
        float artR=Math.min(dp(91),Math.min(w*.245f,h*.14f));
        drawBars(canvas,centerX-artR-dp(45),centerY,cyan,false,0);
        drawBars(canvas,centerX+artR+dp(45),centerY,purple,true,1);
        strokeCircle(canvas,centerX,centerY,artR+dp(14),0x8841aaff,2);
        strokeCircle(canvas,centerX,centerY,artR+dp(10),cyan,2.4f);
        glowCircle(canvas,centerX,centerY,artR,0xff123d82,12);
        p.setShader(new RadialGradient(centerX-artR*.25f,centerY-artR*.35f,artR*1.6f,new int[]{0xff4895ff,0xff0b3b96,0xff02081c},null,Shader.TileMode.CLAMP));
        canvas.drawCircle(centerX,centerY,artR,p); p.setShader(null);
        glowCircle(canvas,centerX+artR*.18f,centerY-artR*.32f,artR*.40f,0xffbfe4ff,8);
        // stylized horizon and silhouette.
        p.setShader(new LinearGradient(centerX,centerY,centerX,centerY+artR,0xff1e63b8,0xff020714,Shader.TileMode.CLAMP));
        rect.set(centerX-artR,centerY,centerX+artR,centerY+artR); canvas.drawRect(rect,p); p.setShader(null);
        text(canvas,"♫",centerX,centerY+dp(14),dp(48),white,true,Paint.Align.CENTER);

        // Track labels and progress.
        float infoY=h*.59f;
        text(canvas,trackTitle,centerX,infoY,19,white,true,Paint.Align.CENTER);
        text(canvas,trackArtist,centerX,infoY+dp(25),12,0xffa9c5e8,false,Paint.Align.CENTER);
        round(canvas,pad,infoY+dp(44),w-pad,infoY+dp(47),dp(2),0x445c8bbb,0,0);
        round(canvas,pad,infoY+dp(44),pad+(w-2*pad)*(durationMs > 0 ? Math.min(1f, (float)positionMs/durationMs) : 0f),infoY+dp(47),dp(2),cyan,0,0);
        text(canvas,timeLabel(positionMs),pad,infoY+dp(65),10,0xffa9c5e8,false,Paint.Align.LEFT);
        text(canvas,timeLabel(durationMs),w-pad,infoY+dp(65),10,0xffa9c5e8,false,Paint.Align.RIGHT);

        // Transport row.
        float controlsY=infoY+dp(112), small=dp(22), hero=dp(31);
        text(canvas,"⇄",centerX-dp(116),controlsY+dp(7),21,0xffa9c5e8,true,Paint.Align.CENTER);
        text(canvas,"◀",centerX-dp(59),controlsY+dp(7),21,white,true,Paint.Align.CENTER);
        glowCircle(canvas,centerX,controlsY,hero,0xff123b86,13);
        strokeCircle(canvas,centerX,controlsY,hero,0xff23b5ff,2.5f);
        text(canvas,playing ? "Ⅱ" : "▶",centerX,controlsY+dp(8),25,white,true,Paint.Align.CENTER);
        text(canvas,"▶",centerX+dp(59),controlsY+dp(7),21,white,true,Paint.Align.CENTER);
        text(canvas,favorite ? "♥" : "♡",centerX+dp(116),controlsY+dp(7),25,0xffff5a86,true,Paint.Align.CENTER);

        // Spatial effect pills.
        float fxY=controlsY+dp(66), gap=dp(9), fxW=(w-2*pad-2*gap)/3;
        round(canvas,pad,fxY,pad+fxW,fxY+dp(34),dp(18),0x99203b78,0xff00bfff,dp(1));
        round(canvas,pad+fxW+gap,fxY,pad+2*fxW+gap,fxY+dp(34),dp(18),0x994b176b,0xffd45aff,dp(1));
        round(canvas,pad+2*(fxW+gap),fxY,w-pad,fxY+dp(34),dp(18),0x99204b38,0xff00e676,dp(1));
        text(canvas,"3D Surround",pad+fxW/2,fxY+dp(22),10,white,true,Paint.Align.CENTER);
        text(canvas,"3D Speakers",pad+fxW+gap+fxW/2,fxY+dp(22),10,white,true,Paint.Align.CENTER);
        text(canvas,"Equalizer",pad+2*(fxW+gap)+fxW/2,fxY+dp(22),10,white,true,Paint.Align.CENTER);

        // Bottom glass navigation.
        float navTop=h-dp(76);
        round(canvas,dp(8),navTop,w-dp(8),h+dp(8),dp(23),0xee101a3e,0x554f83c8,dp(1));
        String[] labels={"خانه","کتابخانه","پخش","علاقه‌مندی","تنظیمات"};
        String[] icons={"⌂","♫","◉","♡","⚙"};
        for(int i=0;i<labels.length;i++){
            float x=w*(i+.5f)/labels.length;
            int color=i==0?cyan:0xff9aafd0;
            text(canvas,icons[i],x,navTop+dp(31),21,color,true,Paint.Align.CENTER);
            text(canvas,labels[i],x,navTop+dp(53),9,color,i==0,Paint.Align.CENTER);
        }
    }

    private void drawBars(Canvas c,float x,float cy,int color,boolean mirror,int offset) {
        float gap=dp(5), bw=dp(4), total=dp(54), start=x-total/2;
        for(int i=0;i<9;i++){
            float factor=spectrum[(i*spectrum.length/9+offset*3)%spectrum.length] > 0 ? .18f+spectrum[(i*spectrum.length/9+offset*3)%spectrum.length]/100f : (float)(.28+Math.abs(Math.sin(i*1.21))*0.72);
            float bh=dp(24)*factor;
            p.setShader(new LinearGradient(0,cy-bh,0,cy+bh,color,0xffb2f7ff,Shader.TileMode.CLAMP));
            rect.set(start+i*(bw+gap),cy-bh,start+i*(bw+gap)+bw,cy+bh);
            c.drawRoundRect(rect,bw,bw,p); p.setShader(null);
            if(mirror){ fill(c,0x4470caff); rect.set(start+i*(bw+gap),cy+bh+dp(4),start+i*(bw+gap)+bw,cy+bh+dp(18)); c.drawRoundRect(rect,bw,bw,p); }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if(e.getAction()==MotionEvent.ACTION_DOWN){ downX=e.getX(); downY=e.getY(); return true; }
        if(e.getAction()==MotionEvent.ACTION_UP){
            float w=getWidth(), h=getHeight(), y=e.getY(), x=e.getX(), pad=dp(20);
            String action=null;
            float navTop=h-dp(76);
            if(y>=navTop){ int tab=Math.min(4,Math.max(0,(int)(x/(w/5f)))); action=new String[]{"home","library","player","favorites","settings"}[tab]; }
            else {
                float infoY=h*.59f, controlsY=infoY+dp(112);
                if (y >= infoY+dp(34) && y <= infoY+dp(55)) {
                    if (seekActions != null && durationMs > 0) {
                        float ratio = Math.max(0f, Math.min(1f, (x-pad)/(w-2*pad)));
                        seekActions.onSeek((int)(durationMs*ratio));
                    }
                    return true;
                }
                if(y>controlsY-dp(38)&&y<controlsY+dp(38)){
                    float dx=x-w/2f;
                    if(Math.abs(dx)<dp(38)){ playing=!playing; invalidate(); action="play"; }
                    else if(dx<0) action=dx<-dp(88)?"shuffle":"previous";
                    else if(dx>dp(88)) { favorite=!favorite; invalidate(); action="favorite"; } else action="next";
                } else if(y>=controlsY+dp(60)&&y<=controlsY+dp(106)){
                    action=x<w/3f?"surround":x<2*w/3f?"speakers":"equalizer";
                } else if(x>w-dp(55)&&y<dp(60)) action="settings";
                else if(x>w-dp(155)&&y<dp(60)) action="library";
            }
            if(actions!=null&&action!=null) actions.onAction(action);
            return true;
        }
        return true;
    }
}
