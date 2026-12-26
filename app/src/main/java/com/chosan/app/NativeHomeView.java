package com.chosan.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class NativeHomeView extends LinearLayout {
    public interface Callbacks {
        void onPlayer();
        void onPlay();
        void onLibrary();
        void onFavorites();
        void onSettings();
        void onImport();
    }
    private Callbacks callbacks;
    private final TextView trackTitle, trackArtist, playButton, libraryCount;
    private boolean playing;

    public NativeHomeView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(22),dp(26),dp(22),dp(18));
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff07142b,0xff080d20,0xff130d2d}));
        TextView brand=label("♫  AYDIN",28,0xfff5fbff,true);
        brand.setGravity(Gravity.CENTER);
        addView(brand,new LayoutParams(-1,dp(56)));
        TextView subtitle=label("MUSIC PLAYER",11,0xff6edff4,true);
        subtitle.setGravity(Gravity.CENTER);
        addView(subtitle,new LayoutParams(-1,dp(22)));

        LinearLayout hero=new LinearLayout(context);
        hero.setOrientation(VERTICAL); hero.setGravity(Gravity.CENTER);
        hero.setPadding(dp(18),dp(22),dp(18),dp(20));
        hero.setBackground(panel(0xff101d39,0xff1a789a,24));
        LayoutParams hp=new LayoutParams(-1,0,1); hp.topMargin=dp(24); hp.bottomMargin=dp(20);
        addView(hero,hp);
        TextView glow=label("♫",54,0xff00dfff,true);
        glow.setGravity(Gravity.CENTER);
        hero.addView(glow,new LayoutParams(-1,dp(90)));
        TextView now=label("در حال پخش",13,0xff8caed7,false);
        now.setGravity(Gravity.CENTER);
        LayoutParams np=new LayoutParams(-1,dp(28)); np.topMargin=dp(12); hero.addView(now,np);
        trackTitle=label("AYDIN Music Player",21,Color.WHITE,true);
        trackTitle.setGravity(Gravity.CENTER);
        LayoutParams tt=new LayoutParams(-1,dp(36)); tt.topMargin=dp(8); hero.addView(trackTitle,tt);
        trackArtist=label("هنوز آهنگی انتخاب نشده است",13,0xff9cb7dc,false);
        trackArtist.setGravity(Gravity.CENTER);
        hero.addView(trackArtist,new LayoutParams(-1,dp(28)));
        playButton=label("▶   پخش موسیقی",16,0xff001a2a,true);
        playButton.setGravity(Gravity.CENTER);
        playButton.setBackground(panel(0xff00d9f5,0xff00d9f5,28));
        LayoutParams pb=new LayoutParams(-1,dp(54)); pb.topMargin=dp(26); hero.addView(playButton,pb);
        playButton.setOnClickListener(v->{if(callbacks!=null)callbacks.onPlay();});
        hero.setOnClickListener(v->{if(callbacks!=null)callbacks.onPlayer();});

        TextView quick=label("دسترسی سریع",16,0xffc7d2fe,true);
        LayoutParams qp=new LayoutParams(-1,dp(30)); addView(quick,qp);
        LinearLayout row1=new LinearLayout(context); row1.setOrientation(HORIZONTAL);
        TextView library=tile("کتابخانه","♫",0xff0e3549), favorites=tile("علاقه‌مندی‌ها","♥",0xff352044);
        row1.addView(library,new LayoutParams(0,dp(82),1));
        LayoutParams fmp=new LayoutParams(0,dp(82),1); fmp.leftMargin=dp(10); row1.addView(favorites,fmp);
        LayoutParams r1=new LayoutParams(-1,-2); r1.topMargin=dp(10); addView(row1,r1);
        library.setOnClickListener(v->{if(callbacks!=null)callbacks.onLibrary();});
        favorites.setOnClickListener(v->{if(callbacks!=null)callbacks.onFavorites();});

        LinearLayout row2=new LinearLayout(context); row2.setOrientation(HORIZONTAL);
        TextView settings=tile("تنظیمات صدا","⚙",0xff172c4a), add=tile("افزودن موسیقی","+ ",0xff153d3d);
        row2.addView(settings,new LayoutParams(0,dp(72),1));
        LayoutParams ap=new LayoutParams(0,dp(72),1); ap.leftMargin=dp(10); row2.addView(add,ap);
        LayoutParams r2=new LayoutParams(-1,-2); r2.topMargin=dp(10); addView(row2,r2);
        settings.setOnClickListener(v->{if(callbacks!=null)callbacks.onSettings();});
        add.setOnClickListener(v->{if(callbacks!=null)callbacks.onImport();});

        libraryCount=label("پخش‌کننده موسیقی اندروید",11,0xff6986ad,false);
        libraryCount.setGravity(Gravity.CENTER);
        LayoutParams foot=new LayoutParams(-1,dp(30)); foot.topMargin=dp(10); addView(libraryCount,foot);
    }
    public void setCallbacks(Callbacks value){callbacks=value;}
    public void setTrack(String title,String artist,int count){
        trackTitle.setText(title==null||title.isEmpty()?"AYDIN Music Player":title);
        trackArtist.setText(artist==null||artist.isEmpty()?"هنوز آهنگی انتخاب نشده است":artist);
        libraryCount.setText(count+" آهنگ در کتابخانه");
    }
    public void setPlaying(boolean value){playing=value;playButton.setText(value?"Ⅱ   توقف پخش":"▶   پخش موسیقی");}
    private TextView tile(String title,String glyph,int color){
        TextView v=label(glyph+"   "+title,14,0xffd9edff,true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(panel(color,0xff315a83,16));
        return v;
    }
    private TextView label(String text,int size,int color,boolean bold){
        TextView v=new TextView(getContext());v.setText(text);v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;
    }
    private GradientDrawable panel(int color,int stroke,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        d.setStroke(dp(1),stroke);return d;
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
}