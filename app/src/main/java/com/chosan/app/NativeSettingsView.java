package com.chosan.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

public final class NativeSettingsView extends LinearLayout {
    public interface Callbacks {
        void onBack();
        void onEqualizer(int bass, int mid, int treble);
        void onVolume(int volume);
        void onSpatial(String mode);
    }
    private final SharedPreferences prefs;
    private final TextView bassValue, midValue, trebleValue, volumeValue, speakers, surround;
    private Callbacks callbacks;
    private String spatialMode = "speakers";
    private int bass=4, mid=1, treble=6, volume=80;

    public NativeSettingsView(Context context) {
        super(context);
        prefs=context.getSharedPreferences("native_audio_settings",Context.MODE_PRIVATE);
        bass=prefs.getInt("bass",4); mid=prefs.getInt("mid",1); treble=prefs.getInt("treble",6);
        volume=prefs.getInt("volume",80); spatialMode=prefs.getString("spatial","speakers");
        setOrientation(VERTICAL);
        setPadding(dp(20),dp(18),dp(20),dp(16));
        setBackgroundColor(0xff040714);

        LinearLayout header=new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=label("‹",32,Color.WHITE,true); back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v->{if(callbacks!=null)callbacks.onBack();});
        header.addView(back,new LayoutParams(dp(42),dp(48)));
        TextView title=label("تنظیمات صدا و اکولایزر",20,0xff00e5ff,true);
        LayoutParams tp=new LayoutParams(0,-2,1); tp.leftMargin=dp(8); header.addView(title,tp);
        addView(header);

        TextView subtitle=label("تنظیم مستقیم پردازش صوتی اندروید",12,0xff9bb5d8,false);
        LayoutParams sub=new LayoutParams(-1,-2); sub.topMargin=dp(6); addView(subtitle,sub);

        TextView fxTitle=label("افکت‌های سه‌بعدی",16,0xffc7d2fe,true);
        LayoutParams ft=new LayoutParams(-1,-2); ft.topMargin=dp(22); addView(fxTitle,ft);
        LinearLayout fx=new LinearLayout(context); fx.setGravity(Gravity.CENTER); fx.setOrientation(HORIZONTAL);
        speakers=fxButton(context,"3D Speakers"); surround=fxButton(context,"3D Surround");
        fx.addView(speakers,new LayoutParams(0,dp(48),1));
        LayoutParams sr=new LayoutParams(0,dp(48),1); sr.leftMargin=dp(10); fx.addView(surround,sr);
        LayoutParams fxl=new LayoutParams(-1,-2); fxl.topMargin=dp(10); addView(fx,fxl);
        speakers.setOnClickListener(v->selectSpatial("speakers"));
        surround.setOnClickListener(v->selectSpatial("surround"));

        TextView eqTitle=label("اکولایزر",16,0xffc7d2fe,true);
        LayoutParams et=new LayoutParams(-1,-2); et.topMargin=dp(24); addView(eqTitle,et);
        LinearLayout panel=new LinearLayout(context); panel.setOrientation(VERTICAL); panel.setPadding(dp(14),dp(12),dp(14),dp(12));
        panel.setBackground(bg(0xff101a32,0xff294a79,14));
        bassValue=label("",12,0xff00e5ff,true); midValue=label("",12,0xff00e5ff,true);
        trebleValue=label("",12,0xff00e5ff,true); volumeValue=label("",12,0xff00e5ff,true);
        addSlider(context,panel,"Bass · بیس",-10,12,bass,bassValue,0);
        addSlider(context,panel,"Mid · میانی",-10,12,mid,midValue,1);
        addSlider(context,panel,"Treble · زیر",-10,12,treble,trebleValue,2);
        addSlider(context,panel,"Volume · حجم صدا",0,100,volume,volumeValue,3);
        LayoutParams pl=new LayoutParams(-1,-2); pl.topMargin=dp(12); addView(panel,pl);
        updateFxButtons();
    }
    public void setCallbacks(Callbacks value){callbacks=value;}
    private void addSlider(Context c,LinearLayout panel,String name,int min,int max,int value,TextView valueLabel,int type){
        LinearLayout row=new LinearLayout(c); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=label(name,13,0xffdbeafe,true);
        row.addView(caption,new LayoutParams(0,-2,1)); row.addView(valueLabel);
        LayoutParams rp=new LayoutParams(-1,-2); rp.topMargin=dp(type==0?0:14); panel.addView(row,rp);
        valueLabel.setText(type==3?value+"%":(value>0?"+":"")+value+" dB");
        SeekBar seek=new SeekBar(c); seek.setMax(max-min); seek.setProgress(value-min);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff00d9f5));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffa78bfa));
        LayoutParams sp=new LayoutParams(-1,dp(34)); panel.addView(seek,sp);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean fromUser){
                int v=progress+min; valueLabel.setText(type==3?v+"%":(v>0?"+":"")+v+" dB");
                if(!fromUser)return;
                if(type==0)bass=v; else if(type==1)mid=v; else if(type==2)treble=v; else volume=v;
                prefs.edit().putInt(type==0?"bass":type==1?"mid":type==2?"treble":"volume",v).apply();
                if(type==3){if(callbacks!=null)callbacks.onVolume(v);}
                else if(callbacks!=null)callbacks.onEqualizer(bass,mid,treble);
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
    }
    private void selectSpatial(String mode){
        spatialMode=spatialMode.equals(mode)?"off":mode;
        prefs.edit().putString("spatial",spatialMode).apply();
        updateFxButtons();
        if(callbacks!=null)callbacks.onSpatial(spatialMode);
    }
    private void updateFxButtons(){
        speakers.setTextColor(spatialMode.equals("speakers")?0xff00e5ff:0xffa9c5e8);
        surround.setTextColor(spatialMode.equals("surround")?0xffc4b5fd:0xffa9c5e8);
        speakers.setBackground(bg(spatialMode.equals("speakers")?0xff12364b:0xff101a32,0xff167c9a,12));
        surround.setBackground(bg(spatialMode.equals("surround")?0xff302454:0xff101a32,0xff6650a4,12));
    }
    private TextView fxButton(Context c,String text){TextView v=label(text,14,0xffa9c5e8,true);v.setGravity(Gravity.CENTER);return v;}
    private TextView label(String text,int size,int color,boolean bold){TextView v=new TextView(getContext());v.setText(text);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private GradientDrawable bg(int color,int stroke,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));d.setStroke(dp(1),stroke);return d;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
}