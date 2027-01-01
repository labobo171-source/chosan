package com.aydin.music;

import android.Manifest;
import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.media.audiofx.Equalizer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Virtualizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import android.content.SharedPreferences;
import java.util.*;

public class MainActivity extends Activity {
    private final ArrayList<Track> tracks = new ArrayList<>();
    private final ArrayList<Track> queue = new ArrayList<>();
    private LinearLayout root, listBox, effectsBox, playerPage, libraryPage, effectsPage;
    private TextView titleText, artistText, timeText, shuffleBtn, repeatBtn;
    private SeekBar seekBar, ampBar;
    private ImageButton playBtn;
    private DustView dust;
    private MediaPlayer player;
    private Visualizer visualizer;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private LoudnessEnhancer loudness;
    private int current = -1, repeatMode = 0, amplifier = 0;
    private boolean shuffle = false, antiBoom = false, softBass = false, surround = false, seeking = false;
    private SharedPreferences prefs;
    private final Random random = new Random();
    private final int purple = Color.rgb(160, 105, 255);
    private final int muted = Color.rgb(160, 160, 180);

    static class Track {
        long id; String title, artist, album; Uri uri; long duration;
        Track(long i, String t, String a, String al, Uri u, long d) {
            id=i; title=t; artist=a; album=al; uri=u; duration=d;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(9,9,20));
        getWindow().setNavigationBarColor(Color.rgb(9,9,20));
        prefs = getSharedPreferences("aydin", MODE_PRIVATE);
        amplifier = prefs.getInt("amp", 0);
        antiBoom = prefs.getBoolean("anti", false);
        softBass = prefs.getBoolean("soft", false);
        surround = prefs.getBoolean("surround", false);
        buildUi();
        requestLibraryPermission();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void buildUi() {
        root = column(); root.setPadding(dp(18),dp(18),dp(18),dp(18));
        root.setBackgroundColor(Color.rgb(9,9,20)); setContentView(root);

        LinearLayout header = row();
        TextView brand = text("AYDIN",24,Color.WHITE); brand.setTypeface(null,1);
        TextView sub = text("  MUSIC PLAYER",10,purple); sub.setLetterSpacing(.18f);
        header.addView(brand); header.addView(sub); root.addView(header);
        TextView intro = text("YOUR SOUND. YOUR SPACE.",10,muted); intro.setPadding(0,dp(4),0,dp(10)); root.addView(intro);

        LinearLayout tabs=row(); tabs.setGravity(Gravity.CENTER); tabs.setPadding(0,0,0,dp(10));
        TextView playTab=modeButton("پخش"), libraryTab=modeButton("کتابخانه"), effectsTab=modeButton("افکت‌ها");
        tabs.addView(playTab,new LinearLayout.LayoutParams(0,-2,1)); tabs.addView(libraryTab,new LinearLayout.LayoutParams(0,-2,1)); tabs.addView(effectsTab,new LinearLayout.LayoutParams(0,-2,1)); root.addView(tabs);

        playerPage=column(); libraryPage=column(); effectsPage=column();
        root.addView(playerPage,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(libraryPage,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(effectsPage,new LinearLayout.LayoutParams(-1,0,1));

        dust = new DustView(); LinearLayout.LayoutParams dustLp=new LinearLayout.LayoutParams(-1,dp(230)); dustLp.gravity=Gravity.CENTER; dustLp.bottomMargin=dp(8); playerPage.addView(dust,dustLp);
        titleText=text("انتخاب آهنگ",19,Color.WHITE); titleText.setGravity(Gravity.CENTER); titleText.setTypeface(null,1); playerPage.addView(titleText);
        artistText=text("کتابخانه موسیقی",13,muted); artistText.setGravity(Gravity.CENTER); artistText.setPadding(0,dp(5),0,dp(8)); playerPage.addView(artistText);
        seekBar=new SeekBar(this); seekBar.setMax(1000); seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(purple)); seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); playerPage.addView(seekBar);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean u){if(u&&player!=null)timeText.setText(fmt(player.getDuration()*p/1000)+"  /  "+fmt(player.getDuration()));}
            public void onStartTrackingTouch(SeekBar b){seeking=true;}
            public void onStopTrackingTouch(SeekBar b){if(player!=null)player.seekTo(player.getDuration()*b.getProgress()/1000);seeking=false;}
        });
        timeText=text("00:00  /  00:00",10,muted); playerPage.addView(timeText);

        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER); controls.setPadding(0,dp(12),0,dp(8));
        shuffleBtn=control("🔀",24); shuffleBtn.setContentDescription("شافل: خاموش");
        TextView prev=control("⏮",34);
        playBtn=new ImageButton(this); playBtn.setImageResource(android.R.drawable.ic_media_play); playBtn.setBackground(bg(purple,50)); playBtn.setColorFilter(Color.WHITE);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(58),dp(58)); pp.setMargins(dp(12),0,dp(12),0);
        TextView next=control("⏭",34);
        repeatBtn=control("🔁",24); repeatBtn.setContentDescription("تکرار: خاموش");
        controls.addView(shuffleBtn); controls.addView(prev); controls.addView(playBtn,pp); controls.addView(next); controls.addView(repeatBtn); playerPage.addView(controls);
        prev.setOnClickListener(v->previous()); next.setOnClickListener(v->next()); playBtn.setOnClickListener(v->togglePlay());
        shuffleBtn.setOnClickListener(v->{shuffle=!shuffle;shuffleBtn.setTextColor(shuffle?purple:muted);shuffleBtn.setContentDescription(shuffle?"شافل روشن":"شافل خاموش");});
        repeatBtn.setOnClickListener(v->{repeatMode=(repeatMode+1)%3;repeatBtn.setText(repeatMode==2?"🔂":"🔁");repeatBtn.setTextColor(repeatMode==0?muted:purple);repeatBtn.setContentDescription(repeatMode==0?"تکرار خاموش":repeatMode==1?"تکرار همه":"تکرار آهنگ");});

        TextView libraryHeading=text("کتابخانه موسیقی",18,Color.WHITE); libraryHeading.setTypeface(null,1); libraryHeading.setPadding(0,dp(8),0,dp(10)); libraryPage.addView(libraryHeading);
        LinearLayout listHeader=row(); TextView libraryTitle=text("آهنگ‌ها",14,muted); listHeader.addView(libraryTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView refresh=text("⟳  اسکن دوباره",12,purple); listHeader.addView(refresh); refresh.setOnClickListener(v->loadTracks()); libraryPage.addView(listHeader);
        ScrollView libraryScroll=new ScrollView(this); libraryScroll.setFillViewport(false); listBox=column(); libraryScroll.addView(listBox); libraryPage.addView(libraryScroll,new LinearLayout.LayoutParams(-1,0,1));

        TextView effectsHeading=text("تنظیم افکت‌های صوتی",18,Color.WHITE); effectsHeading.setTypeface(null,1); effectsHeading.setPadding(0,dp(8),0,dp(10)); effectsPage.addView(effectsHeading);
        effectsBox=column(); effectsBox.setPadding(dp(14),dp(8),dp(14),dp(8)); effectsBox.setBackground(bg(Color.rgb(22,22,39),18)); effectsPage.addView(effectsBox);
        addAmplifier(); addToggle("جلوگیری از کوبش بیس","کاهش فرکانس‌های خیلی پایین",antiBoom,0);
        addToggle("نرم کردن بیس","بیس ملایم و کنترل‌شده",softBass,1);
        addToggle("صدای سه‌بعدی","پهنای استریو مجازی",surround,2);

        playTab.setOnClickListener(v->showPage(0)); libraryTab.setOnClickListener(v->showPage(1)); effectsTab.setOnClickListener(v->showPage(2));
        showPage(0);
    }
    private void showPage(int page){
        playerPage.setVisibility(page==0?View.VISIBLE:View.GONE);
        libraryPage.setVisibility(page==1?View.VISIBLE:View.GONE);
        effectsPage.setVisibility(page==2?View.VISIBLE:View.GONE);
    }
    private TextView control(String s,int size){ TextView t=text(s,size,Color.WHITE); t.setGravity(Gravity.CENTER); return t; }
    private TextView modeButton(String s){ TextView t=text(s,13,muted); t.setPadding(dp(16),dp(10),dp(16),dp(10)); return t; }
    private void section(String s){ TextView t=text(s,15,Color.WHITE); t.setTypeface(null,1); t.setPadding(0,dp(22),0,dp(10)); root.addView(t); }
    private void addAmplifier(){
        LinearLayout box=column(); TextView label=text("آمپلی‌فایر صدا     "+amplifier+" dB",13,Color.WHITE); box.addView(label);
        ampBar=new SeekBar(this); ampBar.setMax(6); ampBar.setProgress(amplifier); ampBar.setProgressTintList(android.content.res.ColorStateList.valueOf(purple)); ampBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); box.addView(ampBar);
        ampBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean u){amplifier=p;label.setText("آمپلی‌فایر صدا     "+p+" dB");if(u){prefs.edit().putInt("amp",p).apply();applyEffects();}}
            public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}
        });
        box.setPadding(0,dp(8),0,dp(8)); effectsBox.addView(box);
    }
    private void addToggle(String name,String detail,boolean initial,int kind){
        LinearLayout r=row(); r.setPadding(0,dp(11),0,dp(11));
        LinearLayout labels=column(); labels.addView(text(name,14,Color.WHITE)); labels.addView(text(detail,10,muted)); r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this); sw.setChecked(initial); sw.setOnCheckedChangeListener((b,on)->{
            if(kind==0){antiBoom=on;prefs.edit().putBoolean("anti",on).apply();}
            if(kind==1){softBass=on;prefs.edit().putBoolean("soft",on).apply();}
            if(kind==2){surround=on;prefs.edit().putBoolean("surround",on).apply();}
            applyEffects();
        }); r.addView(sw); effectsBox.addView(r);
        View line=new View(this); line.setBackgroundColor(Color.rgb(48,48,66)); effectsBox.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }

    private void requestLibraryPermission(){
        String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;
        if(checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED) loadTracks();
        else requestPermissions(new String[]{p},10);
    }
    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] results){
        super.onRequestPermissionsResult(req,perms,results);
        if(req==10&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED) loadTracks();
        if(req==11&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED) startVisualizer();
    }
    private void loadTracks(){
        tracks.clear(); Uri collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.DURATION};
        String selection=MediaStore.Audio.Media.IS_MUSIC+" != 0";
        try(Cursor c=getContentResolver().query(collection,projection,selection,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){
            if(c!=null) while(c.moveToNext()){
                long id=c.getLong(0); tracks.add(new Track(id,c.getString(1),c.getString(2),c.getString(3),ContentUris.withAppendedId(collection,id),c.getLong(4)));
            }
        }catch(Exception e){toast("خواندن فایل‌های صوتی ممکن نشد");}
        renderTracks();
        if(tracks.isEmpty()) toast("آهنگی در حافظه پیدا نشد");
    }
    private void renderTracks(){
        listBox.removeAllViews();
        for(int i=0;i<tracks.size();i++){
            final Track tr=tracks.get(i); final int index=i;
            LinearLayout r=row(); r.setPadding(dp(10),dp(10),dp(6),dp(10)); r.setBackground(bg(Color.rgb(20,20,35),14));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2); rp.bottomMargin=dp(7); listBox.addView(r,rp);
            TextView number=text(String.format(Locale.US,"%02d",i+1),11,purple); r.addView(number);
            LinearLayout info=column(); info.setPadding(dp(10),0,dp(4),0); info.addView(text(tr.title==null?"Unknown":tr.title,13,Color.WHITE)); info.addView(text(tr.artist==null?"Unknown":tr.artist,10,muted));
            r.addView(info,new LinearLayout.LayoutParams(0,-2,1)); r.setOnClickListener(v->playAt(index));
            TextView fav=text(prefs.getBoolean("fav_"+tr.id,false)?"♥":"♡",22,prefs.getBoolean("fav_"+tr.id,false)?purple:muted); r.addView(fav); fav.setPadding(dp(7),0,dp(7),0);
            fav.setOnClickListener(v->{boolean f=!prefs.getBoolean("fav_"+tr.id,false);prefs.edit().putBoolean("fav_"+tr.id,f).apply();fav.setText(f?"♥":"♡");fav.setTextColor(f?purple:muted);});
            TextView share=text("↗",20,muted); share.setPadding(dp(8),0,dp(8),0); r.addView(share); share.setOnClickListener(v->shareTrack(tr));
            TextView del=text("×",24,muted); del.setPadding(dp(8),0,dp(8),0); r.addView(del); del.setOnClickListener(v->deleteTrack(tr));
        }
    }
    private void playAt(int index){
        if(index<0||index>=tracks.size())return;
        current=index; Track t=tracks.get(index);
        releasePlayer();
        try{
            player=new MediaPlayer(); player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(this,t.uri); player.setOnPreparedListener(mp->{titleText.setText(t.title);artistText.setText(t.artist==null?"Unknown artist":t.artist);mp.start();playBtn.setImageResource(android.R.drawable.ic_media_pause);setupEffects(mp.getAudioSessionId());startVisualizer();updateProgress();});
            player.setOnCompletionListener(mp->{if(repeatMode==2){mp.seekTo(0);mp.start();}else if(repeatMode==1||current<tracks.size()-1||shuffle)next();else{playBtn.setImageResource(android.R.drawable.ic_media_play);}});
            player.setOnErrorListener((mp,what,extra)->{toast("پخش این فایل ممکن نیست");return true;});
            player.prepareAsync();
        }catch(Exception e){toast("خطا در باز کردن آهنگ");}
    }
    private void togglePlay(){
        if(player==null){if(!tracks.isEmpty())playAt(0);else toast("ابتدا آهنگ‌ها را اسکن کنید");return;}
        if(player.isPlaying()){player.pause();playBtn.setImageResource(android.R.drawable.ic_media_play);}
        else{player.start();playBtn.setImageResource(android.R.drawable.ic_media_pause);updateProgress();}
    }
    private void next(){
        if(tracks.isEmpty())return;
        int n=shuffle?random.nextInt(tracks.size()):((current+1)%tracks.size()); if(repeatMode==0&&!shuffle&&current==tracks.size()-1){if(player!=null)player.pause();playBtn.setImageResource(android.R.drawable.ic_media_play);return;} playAt(n);
    }
    private void previous(){if(player!=null&&player.getCurrentPosition()>3000){player.seekTo(0);return;}if(tracks.isEmpty())return;playAt(current<=0?tracks.size()-1:current-1);}
    private void updateProgress(){
        if(player==null)return;
        try{if(!seeking&&player.getDuration()>0){seekBar.setProgress((int)(1000L*player.getCurrentPosition()/player.getDuration()));timeText.setText(fmt(player.getCurrentPosition())+"  /  "+fmt(player.getDuration()));}}catch(Exception ignored){}
        seekBar.postDelayed(this::updateProgress,500);
    }
    private String fmt(long ms){return String.format(Locale.US,"%02d:%02d",ms/60000,(ms/1000)%60);}
    private void shareTrack(Track t){try{Intent i=new Intent(Intent.ACTION_SEND);i.setType("audio/*");i.putExtra(Intent.EXTRA_STREAM,t.uri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"اشتراک‌گذاری آهنگ"));}catch(Exception e){toast("اشتراک‌گذاری ممکن نیست");}}
    private void deleteTrack(Track t){
        try{int n=getContentResolver().delete(t.uri,null,null);if(n>0){if(player!=null&&current>=0&&tracks.get(current).id==t.id)releasePlayer();loadTracks();}}
        catch(RecoverableSecurityException e){if(Build.VERSION.SDK_INT>=29){try{startIntentSenderForResult(e.getUserAction().getActionIntent().getIntentSender(),30,null,0,0,0);}catch(android.content.IntentSender.SendIntentException sendError){toast("درخواست تأیید حذف اجرا نشد");}}}
        catch(Exception e){toast("حذف فایل مجاز نیست");}
    }
    @Override protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);if(req==30&&res==RESULT_OK)loadTracks();}
    private void setupEffects(int session){
        releaseEffects();
        try{equalizer=new Equalizer(0,session);equalizer.setEnabled(true);}catch(Exception ignored){}
        try{bassBoost=new BassBoost(0,session);bassBoost.setEnabled(true);}catch(Exception ignored){}
        try{virtualizer=new Virtualizer(0,session);virtualizer.setEnabled(true);}catch(Exception ignored){}
        try{loudness=new LoudnessEnhancer(session);loudness.setEnabled(true);}catch(Exception ignored){}
        applyEffects();
    }
    private void applyEffects(){
        if(equalizer!=null)try{
            short[] range=equalizer.getBandLevelRange(); short min=range[0],max=range[1];
            for(short b=0;b<equalizer.getNumberOfBands();b++){
                int hz=equalizer.getCenterFreq(b)/1000; int level=0;
                if(antiBoom&&hz<100)level-=450;
                if(softBass&&hz>=80&&hz<=250)level+=120;
                if(amplifier>0)level+=amplifier*100;
                equalizer.setBandLevel(b,(short)Math.max(min,Math.min(max,level)));
            }
        }catch(Exception ignored){}
        if(bassBoost!=null)try{bassBoost.setStrength((short)(softBass?180:0));bassBoost.setEnabled(softBass);}catch(Exception ignored){}
        if(virtualizer!=null)try{virtualizer.setStrength((short)(surround?650:0));virtualizer.setEnabled(surround);}catch(Exception ignored){}
        if(loudness!=null)try{loudness.setTargetGain(amplifier*100);loudness.setEnabled(amplifier>0);}catch(Exception ignored){}
    }
    private void startVisualizer(){
        if(player==null)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},11);return;}
        try{
            if(visualizer!=null)visualizer.release();
            visualizer=new Visualizer(player.getAudioSessionId()); visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener(){
                public void onWaveFormDataCapture(Visualizer v,byte[] data,int rate){}
                public void onFftDataCapture(Visualizer v,byte[] data,int rate){dust.setFft(data);}
            },Visualizer.getMaxCaptureRate()/2,false,true);
            visualizer.setEnabled(true);
        }catch(Exception ignored){}
    }
    private void releaseEffects(){
        try{if(equalizer!=null)equalizer.release();}catch(Exception ignored){} equalizer=null;
        try{if(bassBoost!=null)bassBoost.release();}catch(Exception ignored){} bassBoost=null;
        try{if(virtualizer!=null)virtualizer.release();}catch(Exception ignored){} virtualizer=null;
        try{if(loudness!=null)loudness.release();}catch(Exception ignored){} loudness=null;
    }
    private void releasePlayer(){
        try{if(visualizer!=null)visualizer.release();}catch(Exception ignored){} visualizer=null;
        releaseEffects();
        try{if(player!=null){player.stop();player.release();}}catch(Exception ignored){} player=null;
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onDestroy(){releasePlayer();super.onDestroy();}

    private class DustView extends View {
        private final Paint p=new Paint(3); private byte[] fft; private float rotation=0;
        DustView(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        void setFft(byte[] b){fft=b;postInvalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float cx=getWidth()/2f, cy=getHeight()/2f;
            float maxR=Math.min(getWidth(),getHeight())*.43f;
            p.setStyle(Paint.Style.FILL);
            // Soft circular dust cloud: FFT energy controls particle radius and opacity.
            for(int i=0;i<420;i++){
                float angle=(float)(i*2.3999632);
                int bin=fft==null?0:(2+(i*7)%(Math.max(1,fft.length-2)));
                float energy=fft==null?.08f:((fft[bin]&255)/255f);
                float wobble=(float)Math.sin(rotation*2+i*.71f)*dp(3);
                float ring=maxR*(.24f+.76f*((i%97)/97f));
                float spread=energy*dp(24)+dp(2);
                float r=ring+spread+wobble;
                float x=cx+(float)Math.cos(angle+rotation*.08f)*r;
                float y=cy+(float)Math.sin(angle+rotation*.08f)*r*.78f;
                int alpha=Math.min(220,45+(int)(energy*175));
                p.setColor(Color.argb(alpha,190+(int)(energy*50),145+(int)(energy*35),255));
                float dot=dp(1)+(energy*dp(2.2f));
                c.drawCircle(x,y,dot,p);
            }
            // Fine floating particles around the cloud.
            for(int i=0;i<90;i++){
                float angle=i*6.28318f/90f+rotation*.13f;
                float r=maxR*(.82f+.2f*(float)Math.sin(i*1.7f+rotation));
                p.setColor(Color.argb(100,155,125,255));
                c.drawCircle(cx+(float)Math.cos(angle)*r,cy+(float)Math.sin(angle)*r*.8f,dp(1),p);
            }
            rotation+=.018f;
            postInvalidateDelayed(40);
        }om.aydin.music;

import android.Manifest;
import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.media.audiofx.Equalizer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Virtualizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import android.content.SharedPreferences;
import java.util.*;

public class MainActivity extends Activity {
    private final ArrayList<Track> tracks = new ArrayList<>();
    private final ArrayList<Track> queue = new ArrayList<>();
    private LinearLayout root, listBox, effectsBox, playerPage, libraryPage, effectsPage;
    private TextView titleText, artistText, timeText, shuffleBtn, repeatBtn;
    private SeekBar seekBar, ampBar;
    private ImageButton playBtn;
    private DustView dust;
    private MediaPlayer player;
    private Visualizer visualizer;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private LoudnessEnhancer loudness;
    private int current = -1, repeatMode = 0, amplifier = 0;
    private boolean shuffle = false, antiBoom = false, softBass = false, surround = false, seeking = false;
    private SharedPreferences prefs;
    private final Random random = new Random();
    private final int purple = Color.rgb(160, 105, 255);
    private final int muted = Color.rgb(160, 160, 180);

    static class Track {
        long id; String title, artist, album; Uri uri; long duration;
        Track(long i, String t, String a, String al, Uri u, long d) {
            id=i; title=t; artist=a; album=al; uri=u; duration=d;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(9,9,20));
        getWindow().setNavigationBarColor(Color.rgb(9,9,20));
        prefs = getSharedPreferences("aydin", MODE_PRIVATE);
        amplifier = prefs.getInt("amp", 0);
        antiBoom = prefs.getBoolean("anti", false);
        softBass = prefs.getBoolean("soft", false);
        surround = prefs.getBoolean("surround", false);
        buildUi();
        requestLibraryPermission();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void buildUi() {
        root = column(); root.setPadding(dp(18),dp(18),dp(18),dp(18));
        root.setBackgroundColor(Color.rgb(9,9,20)); setContentView(root);

        LinearLayout header = row();
        TextView brand = text("AYDIN",24,Color.WHITE); brand.setTypeface(null,1);
        TextView sub = text("  MUSIC PLAYER",10,purple); sub.setLetterSpacing(.18f);
        header.addView(brand); header.addView(sub); root.addView(header);
        TextView intro = text("YOUR SOUND. YOUR SPACE.",10,muted); intro.setPadding(0,dp(4),0,dp(10)); root.addView(intro);

        LinearLayout tabs=row(); tabs.setGravity(Gravity.CENTER); tabs.setPadding(0,0,0,dp(10));
        TextView playTab=modeButton("پخش"), libraryTab=modeButton("کتابخانه"), effectsTab=modeButton("افکت‌ها");
        tabs.addView(playTab,new LinearLayout.LayoutParams(0,-2,1)); tabs.addView(libraryTab,new LinearLayout.LayoutParams(0,-2,1)); tabs.addView(effectsTab,new LinearLayout.LayoutParams(0,-2,1)); root.addView(tabs);

        playerPage=column(); libraryPage=column(); effectsPage=column();
        root.addView(playerPage,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(libraryPage,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(effectsPage,new LinearLayout.LayoutParams(-1,0,1));

        dust = new DustView(); LinearLayout.LayoutParams dustLp=new LinearLayout.LayoutParams(-1,dp(230)); dustLp.gravity=Gravity.CENTER; dustLp.bottomMargin=dp(8); playerPage.addView(dust,dustLp);
        titleText=text("انتخاب آهنگ",19,Color.WHITE); titleText.setGravity(Gravity.CENTER); titleText.setTypeface(null,1); playerPage.addView(titleText);
        artistText=text("کتابخانه موسیقی",13,muted); artistText.setGravity(Gravity.CENTER); artistText.setPadding(0,dp(5),0,dp(8)); playerPage.addView(artistText);
        seekBar=new SeekBar(this); seekBar.setMax(1000); seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(purple)); seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); playerPage.addView(seekBar);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean u){if(u&&player!=null)timeText.setText(fmt(player.getDuration()*p/1000)+"  /  "+fmt(player.getDuration()));}
            public void onStartTrackingTouch(SeekBar b){seeking=true;}
            public void onStopTrackingTouch(SeekBar b){if(player!=null)player.seekTo(player.getDuration()*b.getProgress()/1000);seeking=false;}
        });
        timeText=text("00:00  /  00:00",10,muted); playerPage.addView(timeText);

        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER); controls.setPadding(0,dp(12),0,dp(8));
        shuffleBtn=control("🔀",24); shuffleBtn.setContentDescription("شافل: خاموش");
        TextView prev=control("⏮",34);
        playBtn=new ImageButton(this); playBtn.setImageResource(android.R.drawable.ic_media_play); playBtn.setBackground(bg(purple,50)); playBtn.setColorFilter(Color.WHITE);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(58),dp(58)); pp.setMargins(dp(12),0,dp(12),0);
        TextView next=control("⏭",34);
        repeatBtn=control("🔁",24); repeatBtn.setContentDescription("تکرار: خاموش");
        controls.addView(shuffleBtn); controls.addView(prev); controls.addView(playBtn,pp); controls.addView(next); controls.addView(repeatBtn); playerPage.addView(controls);
        prev.setOnClickListener(v->previous()); next.setOnClickListener(v->next()); playBtn.setOnClickListener(v->togglePlay());
        shuffleBtn.setOnClickListener(v->{shuffle=!shuffle;shuffleBtn.setTextColor(shuffle?purple:muted);shuffleBtn.setContentDescription(shuffle?"شافل روشن":"شافل خاموش");});
        repeatBtn.setOnClickListener(v->{repeatMode=(repeatMode+1)%3;repeatBtn.setText(repeatMode==2?"🔂":"🔁");repeatBtn.setTextColor(repeatMode==0?muted:purple);repeatBtn.setContentDescription(repeatMode==0?"تکرار خاموش":repeatMode==1?"تکرار همه":"تکرار آهنگ");});

        TextView libraryHeading=text("کتابخانه موسیقی",18,Color.WHITE); libraryHeading.setTypeface(null,1); libraryHeading.setPadding(0,dp(8),0,dp(10)); libraryPage.addView(libraryHeading);
        LinearLayout listHeader=row(); TextView libraryTitle=text("آهنگ‌ها",14,muted); listHeader.addView(libraryTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView refresh=text("⟳  اسکن دوباره",12,purple); listHeader.addView(refresh); refresh.setOnClickListener(v->loadTracks()); libraryPage.addView(listHeader);
        ScrollView libraryScroll=new ScrollView(this); libraryScroll.setFillViewport(false); listBox=column(); libraryScroll.addView(listBox); libraryPage.addView(libraryScroll,new LinearLayout.LayoutParams(-1,0,1));

        TextView effectsHeading=text("تنظیم افکت‌های صوتی",18,Color.WHITE); effectsHeading.setTypeface(null,1); effectsHeading.setPadding(0,dp(8),0,dp(10)); effectsPage.addView(effectsHeading);
        effectsBox=column(); effectsBox.setPadding(dp(14),dp(8),dp(14),dp(8)); effectsBox.setBackground(bg(Color.rgb(22,22,39),18)); effectsPage.addView(effectsBox);
        addAmplifier(); addToggle("جلوگیری از کوبش بیس","کاهش فرکانس‌های خیلی پایین",antiBoom,0);
        addToggle("نرم کردن بیس","بیس ملایم و کنترل‌شده",softBass,1);
        addToggle("صدای سه‌بعدی","پهنای استریو مجازی",surround,2);

        playTab.setOnClickListener(v->showPage(0)); libraryTab.setOnClickListener(v->showPage(1)); effectsTab.setOnClickListener(v->showPage(2));
        showPage(0);
    }
    private void showPage(int page){
        playerPage.setVisibility(page==0?View.VISIBLE:View.GONE);
        libraryPage.setVisibility(page==1?View.VISIBLE:View.GONE);
        effectsPage.setVisibility(page==2?View.VISIBLE:View.GONE);
    }
    private TextView control(String s,int size){ TextView t=text(s,size,Color.WHITE); t.setGravity(Gravity.CENTER); return t; }
    private TextView modeButton(String s){ TextView t=text(s,13,muted); t.setPadding(dp(16),dp(10),dp(16),dp(10)); return t; }
    private void section(String s){ TextView t=text(s,15,Color.WHITE); t.setTypeface(null,1); t.setPadding(0,dp(22),0,dp(10)); root.addView(t); }
    private void addAmplifier(){
        LinearLayout box=column(); TextView label=text("آمپلی‌فایر صدا     "+amplifier+" dB",13,Color.WHITE); box.addView(label);
        ampBar=new SeekBar(this); ampBar.setMax(6); ampBar.setProgress(amplifier); ampBar.setProgressTintList(android.content.res.ColorStateList.valueOf(purple)); ampBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); box.addView(ampBar);
        ampBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean u){amplifier=p;label.setText("آمپلی‌فایر صدا     "+p+" dB");if(u){prefs.edit().putInt("amp",p).apply();applyEffects();}}
            public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}
        });
        box.setPadding(0,dp(8),0,dp(8)); effectsBox.addView(box);
    }
    private void addToggle(String name,String detail,boolean initial,int kind){
        LinearLayout r=row(); r.setPadding(0,dp(11),0,dp(11));
        LinearLayout labels=column(); labels.addView(text(name,14,Color.WHITE)); labels.addView(text(detail,10,muted)); r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this); sw.setChecked(initial); sw.setOnCheckedChangeListener((b,on)->{
            if(kind==0){antiBoom=on;prefs.edit().putBoolean("anti",on).apply();}
            if(kind==1){softBass=on;prefs.edit().putBoolean("soft",on).apply();}
            if(kind==2){surround=on;prefs.edit().putBoolean("surround",on).apply();}
            applyEffects();
        }); r.addView(sw); effectsBox.addView(r);
        View line=new View(this); line.setBackgroundColor(Color.rgb(48,48,66)); effectsBox.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }

    private void requestLibraryPermission(){
        String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;
        if(checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED) loadTracks();
        else requestPermissions(new String[]{p},10);
    }
    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] results){
        super.onRequestPermissionsResult(req,perms,results);
        if(req==10&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED) loadTracks();
        if(req==11&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED) startVisualizer();
    }
    private void loadTracks(){
        tracks.clear(); Uri collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.DURATION};
        String selection=MediaStore.Audio.Media.IS_MUSIC+" != 0";
        try(Cursor c=getContentResolver().query(collection,projection,selection,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){
            if(c!=null) while(c.moveToNext()){
                long id=c.getLong(0); tracks.add(new Track(id,c.getString(1),c.getString(2),c.getString(3),ContentUris.withAppendedId(collection,id),c.getLong(4)));
            }
        }catch(Exception e){toast("خواندن فایل‌های صوتی ممکن نشد");}
        renderTracks();
        if(tracks.isEmpty()) toast("آهنگی در حافظه پیدا نشد");
    }
    private void renderTracks(){
        listBox.removeAllViews();
        for(int i=0;i<tracks.size();i++){
            final Track tr=tracks.get(i); final int index=i;
            LinearLayout r=row(); r.setPadding(dp(10),dp(10),dp(6),dp(10)); r.setBackground(bg(Color.rgb(20,20,35),14));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2); rp.bottomMargin=dp(7); listBox.addView(r,rp);
            TextView number=text(String.format(Locale.US,"%02d",i+1),11,purple); r.addView(number);
            LinearLayout info=column(); info.setPadding(dp(10),0,dp(4),0); info.addView(text(tr.title==null?"Unknown":tr.title,13,Color.WHITE)); info.addView(text(tr.artist==null?"Unknown":tr.artist,10,muted));
            r.addView(info,new LinearLayout.LayoutParams(0,-2,1)); r.setOnClickListener(v->playAt(index));
            TextView fav=text(prefs.getBoolean("fav_"+tr.id,false)?"♥":"♡",22,prefs.getBoolean("fav_"+tr.id,false)?purple:muted); r.addView(fav); fav.setPadding(dp(7),0,dp(7),0);
            fav.setOnClickListener(v->{boolean f=!prefs.getBoolean("fav_"+tr.id,false);prefs.edit().putBoolean("fav_"+tr.id,f).apply();fav.setText(f?"♥":"♡");fav.setTextColor(f?purple:muted);});
            TextView share=text("↗",20,muted); share.setPadding(dp(8),0,dp(8),0); r.addView(share); share.setOnClickListener(v->shareTrack(tr));
            TextView del=text("×",24,muted); del.setPadding(dp(8),0,dp(8),0); r.addView(del); del.setOnClickListener(v->deleteTrack(tr));
        }
    }
    private void playAt(int index){
        if(index<0||index>=tracks.size())return;
        current=index; Track t=tracks.get(index);
        releasePlayer();
        try{
            player=new MediaPlayer(); player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(this,t.uri); player.setOnPreparedListener(mp->{titleText.setText(t.title);artistText.setText(t.artist==null?"Unknown artist":t.artist);mp.start();playBtn.setImageResource(android.R.drawable.ic_media_pause);setupEffects(mp.getAudioSessionId());startVisualizer();updateProgress();});
            player.setOnCompletionListener(mp->{if(repeatMode==2){mp.seekTo(0);mp.start();}else if(repeatMode==1||current<tracks.size()-1||shuffle)next();else{playBtn.setImageResource(android.R.drawable.ic_media_play);}});
            player.setOnErrorListener((mp,what,extra)->{toast("پخش این فایل ممکن نیست");return true;});
            player.prepareAsync();
        }catch(Exception e){toast("خطا در باز کردن آهنگ");}
    }
    private void togglePlay(){
        if(player==null){if(!tracks.isEmpty())playAt(0);else toast("ابتدا آهنگ‌ها را اسکن کنید");return;}
        if(player.isPlaying()){player.pause();playBtn.setImageResource(android.R.drawable.ic_media_play);}
        else{player.start();playBtn.setImageResource(android.R.drawable.ic_media_pause);updateProgress();}
    }
    private void next(){
        if(tracks.isEmpty())return;
        int n=shuffle?random.nextInt(tracks.size()):((current+1)%tracks.size()); if(repeatMode==0&&!shuffle&&current==tracks.size()-1){if(player!=null)player.pause();playBtn.setImageResource(android.R.drawable.ic_media_play);return;} playAt(n);
    }
    private void previous(){if(player!=null&&player.getCurrentPosition()>3000){player.seekTo(0);return;}if(tracks.isEmpty())return;playAt(current<=0?tracks.size()-1:current-1);}
    private void updateProgress(){
        if(player==null)return;
        try{if(!seeking&&player.getDuration()>0){seekBar.setProgress((int)(1000L*player.getCurrentPosition()/player.getDuration()));timeText.setText(fmt(player.getCurrentPosition())+"  /  "+fmt(player.getDuration()));}}catch(Exception ignored){}
        seekBar.postDelayed(this::updateProgress,500);
    }
    private String fmt(long ms){return String.format(Locale.US,"%02d:%02d",ms/60000,(ms/1000)%60);}
    private void shareTrack(Track t){try{Intent i=new Intent(Intent.ACTION_SEND);i.setType("audio/*");i.putExtra(Intent.EXTRA_STREAM,t.uri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"اشتراک‌گذاری آهنگ"));}catch(Exception e){toast("اشتراک‌گذاری ممکن نیست");}}
    private void deleteTrack(Track t){
        try{int n=getContentResolver().delete(t.uri,null,null);if(n>0){if(player!=null&&current>=0&&tracks.get(current).id==t.id)releasePlayer();loadTracks();}}
        catch(RecoverableSecurityException e){if(Build.VERSION.SDK_INT>=29){try{startIntentSenderForResult(e.getUserAction().getActionIntent().getIntentSender(),30,null,0,0,0);}catch(android.content.IntentSender.SendIntentException sendError){toast("درخواست تأیید حذف اجرا نشد");}}}
        catch(Exception e){toast("حذف فایل مجاز نیست");}
    }
    @Override protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);if(req==30&&res==RESULT_OK)loadTracks();}
    private void setupEffects(int session){
        releaseEffects();
        try{equalizer=new Equalizer(0,session);equalizer.setEnabled(true);}catch(Exception ignored){}
        try{bassBoost=new BassBoost(0,session);bassBoost.setEnabled(true);}catch(Exception ignored){}
        try{virtualizer=new Virtualizer(0,session);virtualizer.setEnabled(true);}catch(Exception ignored){}
        try{loudness=new LoudnessEnhancer(session);loudness.setEnabled(true);}catch(Exception ignored){}
        applyEffects();
    }
    private void applyEffects(){
        if(equalizer!=null)try{
            short[] range=equalizer.getBandLevelRange(); short min=range[0],max=range[1];
            for(short b=0;b<equalizer.getNumberOfBands();b++){
                int hz=equalizer.getCenterFreq(b)/1000; int level=0;
                if(antiBoom&&hz<100)level-=450;
                if(softBass&&hz>=80&&hz<=250)level+=120;
                if(amplifier>0)level+=amplifier*100;
                equalizer.setBandLevel(b,(short)Math.max(min,Math.min(max,level)));
            }
        }catch(Exception ignored){}
        if(bassBoost!=null)try{bassBoost.setStrength((short)(softBass?180:0));bassBoost.setEnabled(softBass);}catch(Exception ignored){}
        if(virtualizer!=null)try{virtualizer.setStrength((short)(surround?650:0));virtualizer.setEnabled(surround);}catch(Exception ignored){}
        if(loudness!=null)try{loudness.setTargetGain(amplifier*100);loudness.setEnabled(amplifier>0);}catch(Exception ignored){}
    }
    private void startVisualizer(){
        if(player==null)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},11);return;}
        try{
            if(visualizer!=null)visualizer.release();
            visualizer=new Visualizer(player.getAudioSessionId()); visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener(){
                public void onWaveFormDataCapture(Visualizer v,byte[] data,int rate){}
                public void onFftDataCapture(Visualizer v,byte[] data,int rate){disc.setFft(data);}
            },Visualizer.getMaxCaptureRate()/2,false,true);
            visualizer.setEnabled(true);
        }catch(Exception ignored){}
    }
    private void releaseEffects(){
        try{if(equalizer!=null)equalizer.release();}catch(Exception ignored){} equalizer=null;
        try{if(bassBoost!=null)bassBoost.release();}catch(Exception ignored){} bassBoost=null;
        try{if(virtualizer!=null)virtualizer.release();}catch(Exception ignored){} virtualizer=null;
        try{if(loudness!=null)loudness.release();}catch(Exception ignored){} loudness=null;
    }
    private void releasePlayer(){
        try{if(visualizer!=null)visualizer.release();}catch(Exception ignored){} visualizer=null;
        releaseEffects();
        try{if(player!=null){player.stop();player.release();}}catch(Exception ignored){} player=null;
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onDestroy(){releasePlayer();super.onDestroy();}

    private class DustView extends View {
        private final Paint p=new Paint(3); private byte[] fft; private float rotation=0;
        DustView(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        void setFft(byte[] b){fft=b;postInvalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float cx=getWidth()/2f,cy=getHeight()/2f;float radius=Math.min(cx,cy)*.53f;
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.argb(55,180,130,255));c.drawCircle(cx,cy,radius+dp(22),p);
            p.setStrokeWidth(dp(1));p.setColor(Color.argb(40,255,255,255));c.drawCircle(cx,cy,radius+dp(30),p);
            for(int i=0;i<96;i++){
                float angle=(float)(2*Math.PI*i/96+rotation);float mag=fft==null?0:((fft[(i*2+2)%fft.length]&255)/255f);
                float inner=radius+dp(25), outer=inner+dp(5)+mag*dp(28);
                p.setStrokeWidth(dp(2));p.setStrokeCap(Paint.Cap.ROUND);p.setColor(Color.HSVToColor(230,new float[]{(float)(265+35*mag),.72f,1f}));
                c.drawLine(cx+(float)Math.cos(angle)*inner,cy+(float)Math.sin(angle)*inner,cx+(float)Math.cos(angle)*outer,cy+(float)Math.sin(angle)*outer,p);
            }
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(cx-radius,cy-radius,cx+radius,cy+radius,new int[]{Color.rgb(64,37,104),Color.rgb(17,17,32),Color.rgb(82,44,125)},null,Shader.TileMode.CLAMP));c.drawCircle(cx,cy,radius,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.argb(130,210,185,255));c.drawCircle(cx,cy,radius-dp(8),p);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(11,11,22));c.drawCircle(cx,cy,dp(34),p);p.setColor(purple);c.drawCircle(cx,cy,dp(5),p);
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));p.setTextSize(dp(12));p.setColor(Color.WHITE);c.drawText("AYDIN",cx,cy+radius*.55f,p);
            rotation+=.003f;postInvalidateDelayed(40);
        }
    }
}