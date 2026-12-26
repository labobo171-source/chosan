package com.aydin.music;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.media.audiofx.*;
import android.app.PendingIntent;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final int REQ_AUDIO = 41, REQ_DELETE = 42, REQ_VISUALIZER = 43;
    private final ArrayList<Track> tracks = new ArrayList<>();
    private final HashSet<String> favorites = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Virtualizer virtualizer;
    private EnvironmentalReverb reverb;
    private Equalizer equalizer;
    private Visualizer audioVisualizer;
    private byte[] spectrumFft = new byte[0];
    private boolean visualizerPermissionPending=false;
    private boolean speakersOn=false, surroundOn=false, trebleOn=false, repeatOn=false, shuffleOn=false;
    private int current=-1;
    private LinearLayout root, listBox;
    private TextView titleText, artistText, elapsedText, durationText, playButton;
    private ImageView cover;
    private SeekBar seekBar;
    private EditText search;
    private SpectrumView spectrumLeft, spectrumRight;
    private TextView speakersButton, surroundButton, trebleButton, repeatButton, shuffleButton;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) {
                int pos=player.getCurrentPosition(), dur=player.getDuration();
                seekBar.setMax(Math.max(1,dur)); seekBar.setProgress(pos);
                elapsedText.setText(time(pos)); durationText.setText(time(dur));
            }
            handler.postDelayed(this,500);
        }
    };

    static class Track {
        long id; String title, artist; long duration; Uri uri;
        Track(long i,String t,String a,long d,Uri u){id=i;title=t;artist=a;duration=d;uri=u;}
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(2,7,24));
        getWindow().setNavigationBarColor(Color.rgb(2,7,24));
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildUi();
        loadFavorites();
        if (hasAudioPermission()) loadTracks(); else requestAudioPermission();
        handler.post(ticker);
    }

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private GradientDrawable shape(int color,int strokeColor,int strokeWidth,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if(strokeWidth>0)d.setStroke(dp(strokeWidth),strokeColor); return d;
    }
    private TextView text(String value,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(null,1); return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private void buildUi(){
        ScrollView sc=new ScrollView(this); sc.setFillViewport(true); sc.setBackgroundColor(Color.rgb(2,7,24));
        root=column(); root.setPadding(dp(16),dp(12),dp(16),dp(22)); sc.addView(root); setContentView(sc);

        LinearLayout header=row(); header.setPadding(dp(4),dp(6),dp(4),dp(16));
        TextView logo=text("♫  AYDIN",30,Color.rgb(90,190,255),true); header.addView(logo,new LinearLayout.LayoutParams(0,dp(52),1));
        TextView settings=text("⚙",28,Color.WHITE,true); settings.setGravity(Gravity.CENTER); settings.setBackground(shape(Color.rgb(13,20,55),Color.rgb(62,91,220),2,28)); header.addView(settings,lp(50,48));
        root.addView(header);

        LinearLayout hero=row(); hero.setGravity(Gravity.CENTER); 
        spectrumLeft=new SpectrumView(this); hero.addView(spectrumLeft,new LinearLayout.LayoutParams(0,dp(220),1));
        FrameLayout artFrame=new FrameLayout(this); artFrame.setPadding(dp(7),dp(7),dp(7),dp(7));
        GradientDrawable ring=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.CYAN,Color.BLUE,Color.MAGENTA,Color.CYAN}); ring.setShape(GradientDrawable.OVAL); artFrame.setBackground(ring);
        cover=new ImageView(this); cover.setScaleType(ImageView.ScaleType.CENTER_CROP); cover.setBackground(shape(Color.rgb(9,29,75),Color.WHITE,2,200)); cover.setClipToOutline(true);
        TextView placeholder=text("♫",64,Color.rgb(100,205,255),true); placeholder.setGravity(Gravity.CENTER);
        FrameLayout inner=new FrameLayout(this); inner.setBackground(shape(Color.rgb(5,24,65),Color.rgb(50,140,255),2,200)); inner.addView(cover,new FrameLayout.LayoutParams(-1,-1)); inner.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
        artFrame.addView(inner,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout.LayoutParams artLp=new LinearLayout.LayoutParams(dp(210),dp(210)); artLp.setMargins(dp(4),0,dp(4),0); hero.addView(artFrame,artLp);
        spectrumRight=new SpectrumView(this); hero.addView(spectrumRight,new LinearLayout.LayoutParams(0,dp(220),1));
        root.addView(hero);

        LinearLayout timing=row(); timing.setGravity(Gravity.CENTER); timing.setPadding(0,dp(6),0,dp(4));
        elapsedText=text("00:00",12,Color.LTGRAY,false); durationText=text("00:00",12,Color.LTGRAY,false);
        timing.addView(elapsedText); TextView slash=text("  /  ",12,Color.LTGRAY,false); timing.addView(slash); timing.addView(durationText); root.addView(timing);
        titleText=text("AYDIN MUSIC PLAYER",23,Color.WHITE,true); titleText.setGravity(Gravity.CENTER); titleText.setPadding(0,dp(8),0,0); root.addView(titleText);
        artistText=text("Choose a song from your library",15,Color.rgb(170,195,245),false); artistText.setGravity(Gravity.CENTER); artistText.setPadding(0,dp(4),0,dp(10)); root.addView(artistText);
        seekBar=new SeekBar(this); seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.CYAN)); seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); root.addView(seekBar,lp(-1,32));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){if(u&&player!=null)elapsedText.setText(time(p));}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){if(player!=null)player.seekTo(s.getProgress());}
        });

        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER); controls.setPadding(0,dp(10),0,dp(12));
        TextView prev=control("⏮",24); prev.setOnClickListener(v->previous());
        playButton=control("▶",30); playButton.setOnClickListener(v->togglePlay());
        TextView next=control("⏭",24); next.setOnClickListener(v->next());
        controls.addView(prev,lp(44,44)); LinearLayout.LayoutParams playLp=lp(60,60); playLp.setMargins(dp(12),0,dp(12),0); controls.addView(playButton,playLp); controls.addView(next,lp(44,44));
        TextView shareCurrent=miniAction("↗",Color.CYAN); shareCurrent.setOnClickListener(v->{Track t=currentTrack();if(t!=null)shareTrack(t);});
        TextView favoriteCurrent=miniAction("♡",Color.rgb(255,80,145)); favoriteCurrent.setOnClickListener(v->{Track t=currentTrack();if(t!=null){toggleFavorite(t);favoriteCurrent.setText(favorites.contains(t.uri.toString())?"♥":"♡");}});
        TextView deleteCurrent=miniAction("⌫",Color.rgb(255,100,115)); deleteCurrent.setOnClickListener(v->{Track t=currentTrack();if(t!=null)deleteTrack(t);});
        LinearLayout.LayoutParams actionLp=lp(34,40); actionLp.setMargins(dp(3),0,dp(3),0); controls.addView(shareCurrent,actionLp); controls.addView(favoriteCurrent,actionLp); controls.addView(deleteCurrent,actionLp);
        root.addView(controls);

        LinearLayout modes=row(); modes.setGravity(Gravity.CENTER); modes.setPadding(0,0,0,dp(12));
        repeatButton=mode("↻"); shuffleButton=mode("⤨");
        modes.addView(repeatButton,lp(46,38)); modes.addView(shuffleButton,lp(46,38));
        repeatButton.setTextSize(22); shuffleButton.setTextSize(22);
        repeatButton.setOnClickListener(v->{repeatOn=!repeatOn;styleMode(repeatButton,repeatOn);});
        shuffleButton.setOnClickListener(v->{shuffleOn=!shuffleOn;styleMode(shuffleButton,shuffleOn);}); root.addView(modes);

        LinearLayout effects=row(); effects.setGravity(Gravity.CENTER); 
        speakersButton=effect("◖))  3D Speakers",Color.CYAN); surroundButton=effect("◈  3D Surround",Color.MAGENTA); trebleButton=effect("♬  Treble Boost",Color.GREEN);
        effects.addView(speakersButton,new LinearLayout.LayoutParams(0,dp(42),1)); effects.addView(surroundButton,new LinearLayout.LayoutParams(0,dp(42),1)); effects.addView(trebleButton,new LinearLayout.LayoutParams(0,dp(42),1));
        speakersButton.setOnClickListener(v->{speakersOn=!speakersOn;applyEffects();styleEffect(speakersButton,speakersOn,Color.CYAN);});
        surroundButton.setOnClickListener(v->{surroundOn=!surroundOn;applyEffects();styleEffect(surroundButton,surroundOn,Color.MAGENTA);});
        trebleButton.setOnClickListener(v->{trebleOn=!trebleOn;applyEffects();styleEffect(trebleButton,trebleOn,Color.GREEN);});
        root.addView(effects);

        LinearLayout libraryPanel=column(); libraryPanel.setPadding(dp(12),dp(10),dp(12),dp(12)); libraryPanel.setBackground(shape(Color.rgb(6,14,37),Color.rgb(35,80,155),1,20)); LinearLayout.LayoutParams libraryLp=lp(-1,-2); libraryLp.setMargins(0,dp(22),0,0); root.addView(libraryPanel,libraryLp);
        TextView libraryTitle=text("♫  YOUR MUSIC LIBRARY",17,Color.WHITE,true); libraryTitle.setPadding(dp(2),dp(6),0,dp(10)); libraryPanel.addView(libraryTitle);
        search=new EditText(this); search.setSingleLine(true); search.setTextColor(Color.WHITE); search.setHintTextColor(Color.GRAY); search.setHint("Search songs…"); search.setPadding(dp(14),0,dp(14),0); search.setBackground(shape(Color.rgb(12,20,48),Color.rgb(35,90,180),1,18)); libraryPanel.addView(search,lp(-1,44));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){renderTracks(s.toString());} public void afterTextChanged(android.text.Editable e){}});
        listBox=column(); libraryPanel.addView(listBox);
        TextView refresh=text("⟳  Scan music again",13,Color.CYAN,true); refresh.setGravity(Gravity.CENTER); refresh.setPadding(0,dp(12),0,dp(5)); refresh.setOnClickListener(v->loadTracks()); libraryPanel.addView(refresh);
    }

    private TextView control(String label,int size){TextView t=text(label,size,Color.WHITE,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(Color.rgb(8,17,47),Color.rgb(35,95,210),2,80));return t;}
    private TextView mode(String s){TextView t=text(s,22,Color.WHITE,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(Color.rgb(8,18,47),Color.rgb(48,80,170),1,24));return t;}
    private TextView miniAction(String icon,int color){TextView t=text(icon,19,color,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(Color.rgb(8,18,47),Color.rgb(35,75,135),1,18));return t;}
    private Track currentTrack(){return current>=0&&current<tracks.size()?tracks.get(current):null;}
    private void styleMode(TextView t,boolean on){t.setBackground(shape(on?Color.rgb(5,66,105):Color.rgb(8,18,47),on?Color.CYAN:Color.rgb(48,80,170),2,24));}
    private TextView effect(String label,int color){TextView t=text(label,10,color,true);t.setGravity(Gravity.CENTER);t.setSingleLine(true);t.setBackground(shape(Color.rgb(8,18,47),color,1,18));return t;}
    private void styleEffect(TextView t,boolean on,int color){t.setBackground(shape(on?Color.rgb(15,65,80):Color.rgb(8,18,47),color,2,22));}
    private String time(long ms){return String.format(Locale.US,"%02d:%02d",TimeUnit.MILLISECONDS.toMinutes(ms),TimeUnit.MILLISECONDS.toSeconds(ms)%60);}

    private boolean hasAudioPermission(){String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private void requestAudioPermission(){String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;requestPermissions(new String[]{p},REQ_AUDIO);}
    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] results){super.onRequestPermissionsResult(req,perms,results);if(req==REQ_AUDIO){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)loadTracks();else Toast.makeText(this,"Audio access is needed to show your music.",Toast.LENGTH_LONG).show();}else if(req==REQ_VISUALIZER){visualizerPermissionPending=false;if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED&&player!=null)startAudioVisualizer(player.getAudioSessionId());}}

    private void loadTracks(){
        if(!hasAudioPermission())return;
        tracks.clear();
        String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.DURATION};
        String selection=MediaStore.Audio.Media.IS_MUSIC+" != 0";
        try(Cursor c=getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,projection,selection,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){
            if(c!=null)while(c.moveToNext()){
                long id=c.getLong(0);String title=c.getString(1);String artist=c.getString(2);long dur=c.getLong(3);
                Uri uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,id);
                tracks.add(new Track(id,title==null?"Unknown":title,artist==null?"Unknown artist":artist,dur,uri));
            }
        }catch(Exception e){Toast.makeText(this,"Could not scan music: "+e.getMessage(),Toast.LENGTH_LONG).show();}
        renderTracks(search==null?"":search.getText().toString());
    }
    private void renderTracks(String filter){
        if(listBox==null)return; listBox.removeAllViews(); String q=filter==null?"":filter.toLowerCase(Locale.ROOT); int count=0;
        for(int i=0;i<tracks.size();i++){final int index=i;Track tr=tracks.get(i);if(!tr.title.toLowerCase(Locale.ROOT).contains(q)&&!tr.artist.toLowerCase(Locale.ROOT).contains(q))continue;count++;
            LinearLayout item=row();item.setPadding(dp(9),dp(7),dp(6),dp(7));item.setBackground(shape(Color.rgb(8,17,43),Color.rgb(24,54,110),1,16));LinearLayout.LayoutParams itemLp=lp(-1,66);itemLp.setMargins(0,dp(4),0,dp(4));listBox.addView(item,itemLp);
            TextView num=text("♫",23,Color.CYAN,true);num.setGravity(Gravity.CENTER);item.addView(num,lp(38,48));
            LinearLayout labels=column();labels.setGravity(Gravity.CENTER_VERTICAL);TextView name=text(tr.title,14,Color.WHITE,true);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);TextView sub=text(tr.artist+"  •  "+time(tr.duration),11,Color.LTGRAY,false);sub.setSingleLine(true);labels.addView(name);labels.addView(sub);item.addView(labels,new LinearLayout.LayoutParams(0,-1,1));
            TextView fav=text(favorites.contains(tr.uri.toString())?"♥":"♡",23,Color.rgb(255,65,120),true);fav.setGravity(Gravity.CENTER);item.addView(fav,lp(34,48));fav.setOnClickListener(v->{toggleFavorite(tr);fav.setText(favorites.contains(tr.uri.toString())?"♥":"♡");});
            TextView share=text("•",21,Color.CYAN,true);share.setText("↗");share.setGravity(Gravity.CENTER);item.addView(share,lp(34,48));share.setOnClickListener(v->shareTrack(tr));
            TextView del=text("×",25,Color.rgb(255,90,110),true);del.setGravity(Gravity.CENTER);item.addView(del,lp(32,48));del.setOnClickListener(v->deleteTrack(tr));
            item.setOnClickListener(v->playTrack(index));
        }
        if(count==0){TextView empty=text(tracks.isEmpty()?"No music found. Add audio files to your phone.":"No matching songs.",13,Color.LTGRAY,false);empty.setPadding(dp(8),dp(20),dp(8),dp(20));listBox.addView(empty);}
    }
    private void loadFavorites(){favorites.clear();favorites.addAll(getSharedPreferences("aydin",MODE_PRIVATE).getStringSet("favorites",new HashSet<>()));}
    private void saveFavorites(){getSharedPreferences("aydin",MODE_PRIVATE).edit().putStringSet("favorites",new HashSet<>(favorites)).apply();}
    private void toggleFavorite(Track t){if(!favorites.add(t.uri.toString()))favorites.remove(t.uri.toString());saveFavorites();}
    private void shareTrack(Track t){Intent i=new Intent(Intent.ACTION_SEND);i.setType("audio/*");i.putExtra(Intent.EXTRA_STREAM,t.uri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(Intent.createChooser(i,"Share "+t.title));}catch(Exception e){Toast.makeText(this,"Sharing is unavailable.",Toast.LENGTH_SHORT).show();}}
    private void deleteTrack(Track t){
        new android.app.AlertDialog.Builder(this).setTitle("Delete song?").setMessage("Delete "+t.title+" from device storage?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
            try{
                if(Build.VERSION.SDK_INT>=30){PendingIntent pi=MediaStore.createDeleteRequest(getContentResolver(),Collections.singletonList(t.uri));startIntentSenderForResult(pi.getIntentSender(),REQ_DELETE,null,0,0,0);}
                else {int n=getContentResolver().delete(t.uri,null,null);if(n>0){if(current>=0&&tracks.get(current).uri.equals(t.uri))stopPlayer();loadTracks();}}
            }catch(Exception e){Toast.makeText(this,"Delete was not allowed by Android: "+e.getMessage(),Toast.LENGTH_LONG).show();}
        }).show();
    }
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==REQ_DELETE){if(result==RESULT_OK){stopPlayer();loadTracks();}}}

    private void playTrack(int index){
        if(index<0||index>=tracks.size())return;Track t=tracks.get(index);stopPlayer();current=index;
        try{player=new MediaPlayer();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setDataSource(this,t.uri);player.setOnPreparedListener(mp->{attachEffects(mp.getAudioSessionId());mp.start();playButton.setText("Ⅱ");updateTrackUi(t);});player.setOnCompletionListener(mp->{if(repeatOn)playTrack(current);else next();});player.setOnErrorListener((mp,what,extra)->{Toast.makeText(this,"Cannot play this audio file.",Toast.LENGTH_SHORT).show();stopPlayer();return true;});player.prepareAsync();titleText.setText(t.title);artistText.setText(t.artist);}catch(Exception e){Toast.makeText(this,"Playback error: "+e.getMessage(),Toast.LENGTH_LONG).show();stopPlayer();}
    }
    private void updateTrackUi(Track t){
        titleText.setText(t.title);artistText.setText(t.artist);playButton.setText("Ⅱ");durationText.setText(time(t.duration));
        try{MediaMetadataRetriever mmr=new MediaMetadataRetriever();mmr.setDataSource(this,t.uri);byte[] art=mmr.getEmbeddedPicture();if(art!=null){Bitmap b=BitmapFactory.decodeByteArray(art,0,art.length);cover.setImageBitmap(b);}else cover.setImageDrawable(null);mmr.release();}catch(Exception e){cover.setImageDrawable(null);}
    }
    private void togglePlay(){if(player==null){if(!tracks.isEmpty())playTrack(current>=0?current:0);else Toast.makeText(this,"No songs in your library yet.",Toast.LENGTH_SHORT).show();return;}if(player.isPlaying()){player.pause();playButton.setText("▶");}else{player.start();playButton.setText("Ⅱ");}}
    private void previous(){if(tracks.isEmpty())return;if(player!=null&&player.getCurrentPosition()>4000){player.seekTo(0);return;}playTrack(current<=0?tracks.size()-1:current-1);}
    private void next(){if(tracks.isEmpty())return;int n=shuffleOn?new Random().nextInt(tracks.size()):(current+1)%tracks.size();playTrack(n);}
    private void stopPlayer(){if(player!=null){try{player.stop();player.release();}catch(Exception ignored){}player=null;}releaseEffects();playButton.setText("▶");}
    private void attachEffects(int session){releaseEffects();startAudioVisualizer(session);try{virtualizer=new Virtualizer(0,session);virtualizer.setStrength((short)1000);virtualizer.setEnabled(speakersOn);}catch(Exception ignored){}try{reverb=new EnvironmentalReverb(0,session);reverb.setRoomLevel((short)0);reverb.setRoomHFLevel((short)0);reverb.setDecayTime(5000);reverb.setDecayHFRatio((short)1000);reverb.setReflectionsLevel((short)1000);reverb.setReflectionsDelay(65);reverb.setReverbLevel((short)2000);reverb.setReverbDelay(100);reverb.setDiffusion((short)1000);reverb.setDensity((short)1000);reverb.setEnabled(surroundOn);}catch(Exception ignored){}try{equalizer=new Equalizer(0,session);applyTreble();}catch(Exception ignored){}}
    private void applyEffects(){if(player==null)return;if(virtualizer!=null)try{virtualizer.setEnabled(speakersOn);}catch(Exception ignored){}if(reverb!=null)try{reverb.setEnabled(surroundOn);}catch(Exception ignored){}applyTreble();}
    private void applyTreble(){if(equalizer==null)return;try{short[] range=equalizer.getBandLevelRange();short max=range[1];short bands=equalizer.getNumberOfBands();for(short b=0;b<bands;b++){int freq=equalizer.getCenterFreq(b);short level=(short)(trebleOn&&freq>=2500000?max:0);equalizer.setBandLevel(b,level);}equalizer.setEnabled(trebleOn);}catch(Exception ignored){}}
    private void startAudioVisualizer(int session){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            if(!visualizerPermissionPending){visualizerPermissionPending=true;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQ_VISUALIZER);} return;
        }
        try{audioVisualizer=new Visualizer(session);audioVisualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);audioVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener(){
            public void onWaveFormDataCapture(Visualizer v,byte[] wave,int rate){}
            public void onFftDataCapture(Visualizer v,byte[] fft,int rate){spectrumFft=fft.clone();if(spectrumLeft!=null)spectrumLeft.invalidate();if(spectrumRight!=null)spectrumRight.invalidate();}
        },Visualizer.getMaxCaptureRate()/2,false,true);audioVisualizer.setEnabled(true);}catch(Exception e){if(audioVisualizer!=null){try{audioVisualizer.release();}catch(Exception ignored){}audioVisualizer=null;}}
    }
    private void releaseEffects(){try{if(audioVisualizer!=null){audioVisualizer.setEnabled(false);audioVisualizer.release();audioVisualizer=null;}}catch(Exception ignored){} spectrumFft=new byte[0];try{if(virtualizer!=null){virtualizer.release();virtualizer=null;}}catch(Exception ignored){}try{if(reverb!=null){reverb.release();reverb=null;}}catch(Exception ignored){}try{if(equalizer!=null){equalizer.release();equalizer=null;}}catch(Exception ignored){}}
    @Override protected void onDestroy(){handler.removeCallbacks(ticker);stopPlayer();super.onDestroy();}

    private class SpectrumView extends View {
        Paint p=new Paint(3);
        SpectrumView(Context c){super(c);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();int bars=9;float gap=dp(3),bw=(w-gap*(bars-1))/bars;byte[] fft=spectrumFft;
            for(int i=0;i<bars;i++){float magnitude=0;if(fft.length>4){int bin=Math.min(fft.length/2-1,2+i*2);int re=fft[2*bin],im=fft[2*bin+1];magnitude=(float)Math.hypot(re,im)/128f;}float level=Math.min(1f,magnitude*1.8f);float height=dp(5)+(h*0.82f)*level;float x=i*(bw+gap);p.setShader(new LinearGradient(0,h-height,0,h,new int[]{Color.rgb(0,220,255),Color.rgb(30,95,255),Color.rgb(145,40,255)},null,Shader.TileMode.CLAMP));c.drawRoundRect(x,h-height,x+bw,h,dp(4),dp(4),p);p.setShader(null);}
        }
    }
}
