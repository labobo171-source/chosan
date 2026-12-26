package com.chosan.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

public final class NativePlayerView extends View {
    public interface Actions { void onAction(String action); }
    public interface SeekActions { void onSeek(int positionMs); }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r=new RectF();
    private final Path path=new Path();
    private Actions actions; private SeekActions seekActions;
    private boolean playing,favorite,shuffle,repeat;
    private String trackTitle="AYDIN Music Player",trackArtist="آهنگی انتخاب نشده است";
    private int positionMs,durationMs=252000;
    private final int[] spectrum=new int[12];
    private final float d;
    private final int cyan=0xff00dfff,blue=0xff168cff,purple=0xffd52cff,white=Color.WHITE;

    public NativePlayerView(Context c){super(c);d=getResources().getDisplayMetrics().density;setLayerType(View.LAYER_TYPE_SOFTWARE,null);setFocusable(true);}
    public void setActions(Actions a){actions=a;} public void setSeekActions(SeekActions a){seekActions=a;}
    public void setPlaying(boolean v){playing=v;invalidate();}
    public void setTrack(String t,String a,int duration){trackTitle=t==null||t.trim().isEmpty()?"بدون عنوان":t;trackArtist=a==null||a.trim().isEmpty()?"ناشناخته":a;durationMs=Math.max(0,duration);positionMs=0;invalidate();}
    public void setProgress(int pos,int dur){positionMs=Math.max(0,pos);if(dur>0)durationMs=dur;invalidate();}
    public void setFavorite(boolean v){favorite=v;invalidate();}
    public void setShuffle(boolean v){shuffle=v;invalidate();}
    public void setRepeat(boolean v){repeat=v;invalidate();}
    public void setSpectrum(int[] values){if(values!=null){for(int i=0;i<spectrum.length;i++)spectrum[i]=i<values.length?Math.max(0,Math.min(100,values[i])):0;invalidate();}}
    private float dp(float v){return v*d;}
    private void fill(int color){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);p.clearShadowLayer();}
    private void txt(Canvas c,String s,float x,float y,float size,int color,boolean bold,Paint.Align align){fill(color);p.setTextSize(dp(size));p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextAlign(align);c.drawText(s,x,y,p);}
    private void round(Canvas c,float l,float t,float rr,float b,float rad,int color,int stroke,float sw){r.set(l,t,rr,b);fill(color);c.drawRoundRect(r,rad,rad,p);if(stroke!=0){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(sw);p.setColor(stroke);c.drawRoundRect(r,rad,rad,p);p.setStyle(Paint.Style.FILL);}}
    private void circle(Canvas c,float x,float y,float rad,int color){fill(color);c.drawCircle(x,y,rad,p);}
    private void ring(Canvas c,float x,float y,float rad,int color,float sw){fill(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(sw));c.drawCircle(x,y,rad,p);p.setStyle(Paint.Style.FILL);}
    private void glow(Canvas c,float x,float y,float rad,int color){p.setShader(new RadialGradient(x,y,rad,new int[]{color,color&0x00ffffff},null,Shader.TileMode.CLAMP));p.setShadowLayer(dp(12),0,0,color);c.drawCircle(x,y,rad,p);p.clearShadowLayer();p.setShader(null);}
    private String time(int ms){int s=Math.max(0,ms/1000);return String.format(java.util.Locale.US,"%02d:%02d",s/60,s%60);}

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float w=getWidth(),h=getHeight(),pad=dp(18),cx=w/2;
        p.setShader(new LinearGradient(0,0,w,h,0xff020714,0xff05091d,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);
        glow(c,dp(-30),h*.36f,dp(150),0x25308dff);glow(c,w+dp(25),h*.39f,dp(145),0x22d52cff);

        // Branded header
        txt(c,"♫",pad+dp(3),dp(48),31,cyan,true,Paint.Align.LEFT);
        txt(c,"AYDIN",pad+dp(39),dp(48),29,white,true,Paint.Align.LEFT);
        round(c,w-dp(154),dp(17),w-dp(58),dp(50),dp(19),0x99101a3c,0xff3559a0,dp(1));
        txt(c,"Music Player",w-dp(106),dp(38),12,0xffedf5ff,true,Paint.Align.CENTER);
        ring(c,w-dp(29),dp(34),dp(14),0xff4169b2,1.2f);txt(c,"⚙",w-dp(29),dp(39),17,white,true,Paint.Align.CENTER);

        // Album-art ring and illustrated moonlit musician scene.
        float cy=h*.215f,ar=Math.min(w*.225f,h*.165f);
        glow(c,cx,cy,ar+dp(13),0x5520aaff);
        ring(c,cx,cy,ar+dp(14),0xff1263bf,dp(2));ring(c,cx,cy,ar+dp(9),cyan,dp(3));
        ring(c,cx,cy,ar+dp(5),0xff5b38ff,dp(1));
        int save=c.save();path.reset();path.addCircle(cx,cy,ar,Path.Direction.CW);c.clipPath(path);
        p.setShader(new RadialGradient(cx,cy-ar*.35f,ar*1.7f,new int[]{0xff146ce0,0xff063d94,0xff02091d},null,Shader.TileMode.CLAMP));c.drawCircle(cx,cy,ar,p);p.setShader(null);
        // Moon
        glow(c,cx+ar*.28f,cy-ar*.25f,ar*.42f,0xffdceeff);circle(c,cx+ar*.28f,cy-ar*.25f,ar*.37f,0xffd9e8ff);
        circle(c,cx+ar*.16f,cy-ar*.37f,ar*.07f,0xffb5c9e8);circle(c,cx+ar*.42f,cy-ar*.12f,ar*.045f,0xffa7bee4);
        // Stars
        for(int i=0;i<18;i++){float sx=cx-ar*.88f+(i*37%100)/100f*ar*1.76f,sy=cy-ar*.8f+(i*23%100)/100f*ar*1.25f;circle(c,sx,sy,dp(i%3==0?1.4f:.8f),0xffc7eaff);}
        // Distant water and horizon
        p.setShader(new LinearGradient(0,cy+ar*.24f,0,cy+ar,0xff145ca8,0xff020716,Shader.TileMode.CLAMP));c.drawRect(cx-ar,cy+ar*.22f,cx+ar,cy+ar,p);p.setShader(null);
        for(int i=0;i<5;i++){fill(0x668acbff);p.setStrokeWidth(dp(1));float yy=cy+ar*(.37f+i*.105f);c.drawLine(cx-ar*.55f,yy,cx+ar*.75f,yy,p);}
        // Tree silhouette on left
        fill(0xff020713);path.reset();path.moveTo(cx-ar,cy+ar*.35f);path.cubicTo(cx-ar*.72f,cy+ar*.05f,cx-ar*.72f,cy-ar*.15f,cx-ar*.82f,cy-ar*.58f);path.cubicTo(cx-ar*.48f,cy-ar*.42f,cx-ar*.53f,cy-ar*.12f,cx-ar*.38f,cy+ar*.1f);path.lineTo(cx-ar*.52f,cy+ar);path.lineTo(cx-ar,cy+ar);path.close();c.drawPath(path,p);
        // Seated guitarist silhouette
        fill(0xff02040b);p.setStrokeWidth(dp(4));p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx+ar*.02f,cy+ar*.22f,cx-ar*.08f,cy+ar*.58f,p);c.drawLine(cx-ar*.08f,cy+ar*.58f,cx+ar*.48f,cy+ar*.68f,p);
        c.drawLine(cx+ar*.1f,cy+ar*.38f,cx+ar*.42f,cy+ar*.53f,p);c.drawLine(cx+ar*.42f,cy+ar*.53f,cx+ar*.69f,cy+ar*.46f,p);
        circle(c,cx-ar*.05f,cy+ar*.08f,ar*.105f,0xff02040b);
        r.set(cx-ar*.32f,cy+ar*.30f,cx+ar*.25f,cy+ar*.66f);p.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,0xffa85a28,0xff35160e,Shader.TileMode.CLAMP));c.drawOval(r,p);p.setShader(null);
        ring(c,cx-ar*.04f,cy+ar*.49f,ar*.10f,0xffd49a5e,1);
        c.restoreToCount(save);
        // Album ring progress marker
        float prog=durationMs>0?Math.min(1f,(float)positionMs/durationMs):0f;double angle=-Math.PI/2+prog*Math.PI*2;
        float px=cx+(float)Math.cos(angle)*(ar+dp(10)),py=cy+(float)Math.sin(angle)*(ar+dp(10));glow(c,px,py,dp(6),0xfff3eaff);circle(c,px,py,dp(5),white);
        // Dynamic visualizer wings
        drawSpectrum(c,cx-ar-dp(55),cy,false);drawSpectrum(c,cx+ar+dp(55),cy,true);

        // Side actions and track details
        float titleY=h*.445f;
        buttonCircle(c,dp(48),titleY+dp(1),dp(31),0xff163d91,0xff247fff);
        txt(c,favorite?"♥":"♥",dp(48),titleY+dp(10),29,0xffff315f,true,Paint.Align.CENTER);
        buttonCircle(c,w-dp(48),titleY+dp(1),dp(31),0xff163d91,0xff247fff);
        fill(white);p.setStrokeWidth(dp(2.4f));p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(w-dp(48),titleY-dp(7),w-dp(59),titleY,p);
        c.drawLine(w-dp(48),titleY-dp(7),w-dp(37),titleY,p);
        c.drawLine(w-dp(48),titleY-dp(7),w-dp(48),titleY+dp(9),p);
        circle(c,w-dp(48),titleY-dp(8),dp(5),white);
        circle(c,w-dp(59),titleY+dp(1),dp(5),white);
        circle(c,w-dp(37),titleY+dp(1),dp(5),white);
        txt(c,trackTitle,cx,titleY+dp(7),23,white,true,Paint.Align.CENTER);
        txt(c,trackArtist,cx,titleY+dp(35),17,0xffa9c5e8,true,Paint.Align.CENTER);

        // Playback progress belongs below track information, never over album artwork.
        float barY=h*.535f;
        round(c,pad,barY,w-pad,barY+dp(3),dp(2),0xff1a2b4d,0,0);
        float progressWidth=(w-2*pad)*prog;
        if(progressWidth>dp(2))round(c,pad,barY,pad+progressWidth,barY+dp(3),dp(2),cyan,0,0);
        txt(c,time(positionMs),pad,barY+dp(22),11,0xffb6c8e3,false,Paint.Align.LEFT);
        txt(c,time(durationMs),w-pad,barY+dp(22),11,0xffb6c8e3,false,Paint.Align.RIGHT);

        // Five large transport controls
        float controlsY=h*.60f;
        transport(c,cx-dp(137),controlsY,dp(34),shuffle?0xff075c9c:0xff111a3a,shuffle?cyan:0xff304c88);
        txt(c,repeat?"↻":"⇄",cx-dp(137),controlsY+dp(9),29,repeat?cyan:0xffa9c9ed,true,Paint.Align.CENTER);
        transport(c,cx-dp(67),controlsY,dp(32),0xff111a3a,0xff304c88);
        txt(c,"|◀",cx-dp(67),controlsY+dp(8),25,white,true,Paint.Align.CENTER);
        transport(c,cx,controlsY,dp(48),0xff092e68,0xff11baff);
        glow(c,cx,controlsY,dp(46),0x5530aaff);ring(c,cx,controlsY,dp(47),0xff00bfff,dp(3));
        txt(c,playing?"Ⅱ":"▶",cx,controlsY+dp(11),34,white,true,Paint.Align.CENTER);
        transport(c,cx+dp(67),controlsY,dp(32),0xff111a3a,0xff304c88);
        txt(c,"▶|",cx+dp(67),controlsY+dp(8),25,white,true,Paint.Align.CENTER);
        transport(c,cx+dp(137),controlsY,dp(34),shuffle?0xff27105c:0xff111a3a,shuffle?purple:0xff394b91);
        txt(c,"⤨",cx+dp(137),controlsY+dp(8),29,shuffle?purple:0xffa8c6ed,true,Paint.Align.CENTER);

        // Three feature pills in the same order as the reference
        float fy=h*.735f,gap=dp(10),fw=(w-2*pad-2*gap)/3;
        neonPill(c,pad,fy,pad+fw,fy+dp(40),0xff063a78,0xff00aaff);
        neonPill(c,pad+fw+gap,fy,pad+2*fw+gap,fy+dp(40),0xff34105c,0xffbd3cff);
        neonPill(c,pad+2*(fw+gap),fy,w-pad,fy+dp(40),0xff06452d,0xff00ef83);
        txt(c,"◖))",pad+dp(30),fy+dp(26),17,cyan,true,Paint.Align.CENTER);txt(c,"3D Speakers",pad+fw*.64f,fy+dp(26),12,white,true,Paint.Align.CENTER);
        txt(c,"◇",pad+fw+gap+dp(27),fy+dp(28),22,0xffd55bff,true,Paint.Align.CENTER);txt(c,"3D Surround",pad+fw+gap+fw*.65f,fy+dp(26),12,white,true,Paint.Align.CENTER);
        txt(c,"▮",pad+2*(fw+gap)+dp(24),fy+dp(27),20,0xff00ef83,true,Paint.Align.CENTER);txt(c,"Treble Boost",pad+2*(fw+gap)+fw*.64f,fy+dp(26),12,white,true,Paint.Align.CENTER);

        // Bottom dock
        float navY=h-dp(82);round(c,dp(8),navY,w-dp(8),h+dp(8),dp(24),0xee101b3d,0xff263d70,dp(1));
        String[] icons={"⌂","▣","♥","☷","⚙"},labels={"خانه","کتابخانه","علاقه‌مندی‌ها","افکت‌های صوتی","تنظیمات"};
        for(int i=0;i<5;i++){float x=w*(i+.5f)/5;int col=i==0?cyan:0xffd5e0f6;txt(c,icons[i],x,navY+dp(31),25,col,true,Paint.Align.CENTER);txt(c,labels[i],x,navY+dp(58),10,col,i==0,Paint.Align.CENTER);}
        round(c,w*.04f,navY+dp(68),w*.18f,navY+dp(71),dp(2),cyan,0,0);
    }
    private void drawSpectrum(Canvas c,float x,float y,boolean right){
        float bw=dp(3.2f),gap=dp(5.2f),start=x-dp(27);
        for(int i=0;i<9;i++){int v=spectrum[(i*12/9+(right?3:0))%12];float f=v>0?.2f+v/100f:(float)(.28+Math.abs(Math.sin(i*1.1))*0.72);float bh=dp(29)*f;
            p.setShader(new LinearGradient(0,y-bh,0,y+bh, right?purple:cyan,0xffb2f6ff,Shader.TileMode.CLAMP));r.set(start+i*(bw+gap),y-bh,start+i*(bw+gap)+bw,y+bh);c.drawRoundRect(r,bw,bw,p);p.setShader(null);}
    }
    private void buttonCircle(Canvas c,float x,float y,float radius,int color,int stroke){glow(c,x,y,radius+dp(4),0x332b80ff);circle(c,x,y,radius,color);ring(c,x,y,radius,stroke,dp(1.4f));}
    private void transport(Canvas c,float x,float y,float radius,int color,int stroke){buttonCircle(c,x,y,radius,color,stroke);}
    private void neonPill(Canvas c,float l,float t,float rr,float b,int color,int stroke){round(c,l,t,rr,b,dp(24),color,stroke,dp(1.4f));}

    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getAction()==MotionEvent.ACTION_DOWN)return true;
        if(e.getAction()==MotionEvent.ACTION_UP){float w=getWidth(),h=getHeight(),x=e.getX(),y=e.getY(),pad=dp(18);String a=null;
            float navY=h-dp(82);if(y>=navY){int tab=Math.min(4,Math.max(0,(int)(x/(w/5f))));a=new String[]{"home","library","favorites","equalizer","settings"}[tab];}
            else if(y>=h*.72f&&y<=h*.79f){float fw=(w-2*pad-dp(20))/3;a=x<pad+fw+dp(4)?"speakers":x<pad+2*fw+dp(14)?"surround":"treble";}
            else if(y>=h*.57f&&y<=h*.67f){float dx=x-w/2f;if(Math.abs(dx)<dp(49)){playing=!playing;invalidate();a="play";}else if(dx<-dp(100))a="repeat";else if(dx<-dp(32))a="previous";else if(dx>dp(100))a="shuffle";else a="next";}
            else if(y>=h*.425f&&y<=h*.50f){if(x<w*.22f){favorite=!favorite;invalidate();a="favorite";}else if(x>w*.78f)a="share";}
            else if(y>=h*.525f&&y<=h*.565f&&seekActions!=null&&durationMs>0){float ratio=Math.max(0,Math.min(1,(x-pad)/(w-2*pad)));seekActions.onSeek((int)(durationMs*ratio));return true;}
            else if(y<dp(60)){a=x>w-dp(55)?"settings":x>w-dp(160)?"player":null;}
            if(actions!=null&&a!=null)actions.onAction(a);return true;
        }return true;
    }
}
