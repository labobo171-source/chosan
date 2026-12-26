package com.chosan.app;

import android.Manifest;
import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int IMPORT_AUDIO_REQUEST=4102, AUDIO_PERMISSION_REQUEST=4103,
            NOTIFICATION_PERMISSION_REQUEST=4104, VISUALIZER_PERMISSION_REQUEST=4105,
            DELETE_PERMISSION_REQUEST=4110;
    private FrameLayout rootLayout;
    private NativePlayerView nativePlayerView;
    private NativeLibraryView nativeLibraryView;
    private NativeSettingsView nativeSettingsView;
    private NativeHomeView nativeHomeView;
    private MediaPlayer nativePlayer;
    private Virtualizer spatializer;
    private Equalizer equalizer;
    private Visualizer visualizer;
    private AudioManager audioManager;
    private android.media.AudioFocusRequest audioFocusRequest;
    private Uri pendingDeleteUri;
    private ContentObserver audioObserver;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService libraryExecutor=Executors.newSingleThreadExecutor();
    private JSONArray audioTracks=new JSONArray();
    private int currentTrackIndex=-1, audioTrackCount=0;
    private boolean libraryScanInProgress=false, libraryScanPending=false, shuffleEnabled=false, repeatOne=false, trebleBoost=false;
    private float playerVolume=0.8f;
    private int bassDb=4, midDb=1, trebleDb=6, spatialStrength=1000;
    private String spatialMode="speakers", currentTitle="AYDIN Music Player", currentArtist="هنوز آهنگی انتخاب نشده است";

    private final AudioManager.OnAudioFocusChangeListener audioFocusListener=change->{
        if(nativePlayer==null)return;
        try{
            if(change==AudioManager.AUDIOFOCUS_GAIN)nativePlayer.setVolume(playerVolume,playerVolume);
            else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)nativePlayer.setVolume(playerVolume*.25f,playerVolume*.25f);
            else if(change<0){nativePlayer.pause();syncPlaybackState(false);}
        }catch(Exception ignored){}
    };

    private final BroadcastReceiver mediaControlReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            String command=intent.getStringExtra("command");
            if("play".equals(command))togglePlayback();
            else if("pause".equals(command))pausePlayback();
            else if("next".equals(command))playAdjacentTrack(true);
            else if("previous".equals(command))playAdjacentTrack(false);
            else if("seek".equals(command)&&nativePlayer!=null){
                try{long pos=intent.getLongExtra(PlaybackNotificationService.EXTRA_SEEK_POSITION,0);
                    nativePlayer.seekTo((int)Math.max(0,Math.min((long)safeDuration(),pos)));
                    if(nativePlayerView!=null)nativePlayerView.setProgress(nativePlayer.getCurrentPosition(),safeDuration());
                    updatePlaybackNotification(nativePlayer.isPlaying());
                }catch(IllegalStateException ignored){}
            }
        }
    };

    private String audioPermission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
    private boolean hasAudioPermission(){return Build.VERSION.SDK_INT<23||checkSelfPermission(audioPermission())==PackageManager.PERMISSION_GRANTED;}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
        android.content.SharedPreferences prefs=getSharedPreferences("native_audio_settings",MODE_PRIVATE);
        bassDb=prefs.getInt("bass",4);midDb=prefs.getInt("mid",1);trebleDb=prefs.getInt("treble",6);
        playerVolume=prefs.getInt("volume",80)/100f;spatialMode=prefs.getString("spatial","speakers");

        rootLayout=new FrameLayout(this);
        nativePlayerView=new NativePlayerView(this);
        nativePlayerView.setVisibility(View.GONE);
        nativePlayerView.setActions(this::handleNativePlayerAction);
        nativePlayerView.setSeekActions(position->{if(nativePlayer!=null)try{nativePlayer.seekTo(position);}catch(IllegalStateException ignored){}});
        nativeLibraryView=new NativeLibraryView(this);
        nativeLibraryView.setVisibility(View.GONE);
        nativeLibraryView.setCallbacks(new NativeLibraryView.Callbacks(){
            @Override public void onBack(){showNativePlayer();}
            @Override public void onTrackSelected(String uri,String title,String artist){currentTrackIndex=findTrackIndex(uri);playNative(uri,title,artist);showNativePlayer();}
            @Override public void onShare(String uri,String title,String artist){shareTrack(uri,title,artist);}
            @Override public void onDelete(String uri,String title){requestDeleteAudio(uri);}
            @Override public void onFavoriteChanged(String uri,boolean favorite){if(uri.equals(currentTrackUri()))nativePlayerView.setFavorite(favorite);}
        });
        nativeSettingsView=new NativeSettingsView(this);
        nativeSettingsView.setVisibility(View.GONE);
        nativeSettingsView.setCallbacks(new NativeSettingsView.Callbacks(){
            @Override public void onBack(){showNativePlayer();}
            @Override public void onEqualizer(int bass,int mid,int treble){setEqualizerValues(bass,mid,treble);}
            @Override public void onVolume(int volume){setPlayerVolume(volume/100f);}
            @Override public void onSpatial(String mode){setSpatialMode(mode);}
        });
        nativeHomeView=new NativeHomeView(this);
        nativeHomeView.setCallbacks(new NativeHomeView.Callbacks(){
            @Override public void onPlayer(){showNativePlayer();}
            @Override public void onPlay(){handleNativePlayerAction("play");}
            @Override public void onLibrary(){showNativeLibrary(false);}
            @Override public void onFavorites(){showNativeLibrary(true);}
            @Override public void onSettings(){showNativeSettings();}
            @Override public void onImport(){requestImportAudio();}
        });
        rootLayout.addView(nativePlayerView,new FrameLayout.LayoutParams(-1,-1));
        rootLayout.addView(nativeLibraryView,new FrameLayout.LayoutParams(-1,-1));
        rootLayout.addView(nativeSettingsView,new FrameLayout.LayoutParams(-1,-1));
        rootLayout.addView(nativeHomeView,new FrameLayout.LayoutParams(-1,-1));
        setContentView(rootLayout);
        // Open directly on the reference-style AYDIN player screen.
        showNativePlayer();

        IntentFilter filter=new IntentFilter(PlaybackNotificationService.ACTION_CONTROL);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(mediaControlReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(mediaControlReceiver,filter);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATION_PERMISSION_REQUEST);

        if(hasAudioPermission()){sendCachedAudioLibrary();registerAudioObserver();scanAudioLibrary();}
        else if(Build.VERSION.SDK_INT>=23)requestPermissions(new String[]{audioPermission()},AUDIO_PERMISSION_REQUEST);
    }

    @Override protected void onResume(){super.onResume();if(hasAudioPermission())handler.postDelayed(this::scanAudioLibrary,250);}

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==NOTIFICATION_PERMISSION_REQUEST)return;
        if(requestCode==VISUALIZER_PERMISSION_REQUEST){if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)startVisualizer();return;}
        if(requestCode==AUDIO_PERMISSION_REQUEST){
            if(hasAudioPermission()){sendCachedAudioLibrary();registerAudioObserver();scanAudioLibrary();}
            else Toast.makeText(this,"برای نمایش آهنگ‌ها اجازه دسترسی به صدا لازم است.",Toast.LENGTH_LONG).show();
        }
    }

    private void showOnly(View target){
        nativeHomeView.setVisibility(target==nativeHomeView?View.VISIBLE:View.GONE);
        nativePlayerView.setVisibility(target==nativePlayerView?View.VISIBLE:View.GONE);
        nativeLibraryView.setVisibility(target==nativeLibraryView?View.VISIBLE:View.GONE);
        nativeSettingsView.setVisibility(target==nativeSettingsView?View.VISIBLE:View.GONE);
        target.bringToFront();
    }
    private void showNativeHome(){if(nativeHomeView==null)return;nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);nativeHomeView.setPlaying(nativePlayer!=null&&isPlaying());showOnly(nativeHomeView);}
    private void showNativePlayer(){if(nativePlayerView==null)return;nativePlayerView.setTrack(currentTitle,currentArtist,safeDuration());nativePlayerView.setPlaying(nativePlayer!=null&&isPlaying());nativePlayerView.setFavorite(isCurrentFavorite());nativePlayerView.setShuffle(shuffleEnabled);nativePlayerView.setRepeat(repeatOne);showOnly(nativePlayerView);}
    private void showNativeLibrary(boolean favorites){nativeLibraryView.setTracks(audioTracks);nativeLibraryView.showFavorites(favorites);showOnly(nativeLibraryView);}
    private void showNativeSettings(){showOnly(nativeSettingsView);}
    private boolean isPlaying(){try{return nativePlayer!=null&&nativePlayer.isPlaying();}catch(IllegalStateException e){return false;}}
    private int safeDuration(){try{return nativePlayer==null?0:nativePlayer.getDuration();}catch(IllegalStateException e){return 0;}}
    private String currentTrackUri(){if(currentTrackIndex<0||currentTrackIndex>=audioTracks.length())return "";JSONObject o=audioTracks.optJSONObject(currentTrackIndex);return o==null?"":o.optString("uri");}

    private void handleNativePlayerAction(String action){
        if("play".equals(action))togglePlayback();
        else if("previous".equals(action))playAdjacentTrack(false);
        else if("next".equals(action))playAdjacentTrack(true);
        else if("shuffle".equals(action)){shuffleEnabled=!shuffleEnabled;nativePlayerView.setShuffle(shuffleEnabled);Toast.makeText(this,shuffleEnabled?"پخش تصادفی روشن شد":"پخش تصادفی خاموش شد",Toast.LENGTH_SHORT).show();}
        else if("repeat".equals(action)){repeatOne=!repeatOne;nativePlayerView.setRepeat(repeatOne);Toast.makeText(this,repeatOne?"تکرار همین آهنگ روشن شد":"تکرار آهنگ خاموش شد",Toast.LENGTH_SHORT).show();}
        else if("share".equals(action)){String uri=currentTrackUri();if(!uri.isEmpty())shareTrack(uri,currentTitle,currentArtist);}
        else if("treble".equals(action)){trebleBoost=!trebleBoost;trebleDb=trebleBoost?12:6;setEqualizerValues(bassDb,midDb,trebleDb);Toast.makeText(this,trebleBoost?"تقویت صدای زیر روشن شد":"تقویت صدای زیر خاموش شد",Toast.LENGTH_SHORT).show();}
        else if("favorite".equals(action))toggleCurrentFavorite();
        else if("speakers".equals(action))setSpatialMode("speakers".equals(spatialMode)?"off":"speakers");
        else if("surround".equals(action))setSpatialMode("surround".equals(spatialMode)?"off":"surround");
        else if("equalizer".equals(action)||"settings".equals(action))showNativeSettings();
        else if("library".equals(action))showNativeLibrary(false);
        else if("favorites".equals(action))showNativeLibrary(true);
        else if("home".equals(action))showNativeHome();
        else if("player".equals(action))showNativePlayer();
    }

    private void togglePlayback(){
        if(nativePlayer==null){if(audioTracks.length()>0)playTrackAt(currentTrackIndex<0?0:currentTrackIndex);else showNativeLibrary(false);return;}
        if(isPlaying())pausePlayback();
        else try{nativePlayer.start();startVisualizer();syncPlaybackState(true);}catch(Exception e){Toast.makeText(this,"پخش آهنگ ممکن نیست.",Toast.LENGTH_SHORT).show();}
    }
    private void pausePlayback(){if(nativePlayer!=null&&isPlaying())try{nativePlayer.pause();}catch(Exception ignored){}if(visualizer!=null)try{visualizer.setEnabled(false);}catch(Exception ignored){}syncPlaybackState(false);}
    private void syncPlaybackState(boolean playing){
        if(nativePlayerView!=null)nativePlayerView.setPlaying(playing);
        if(nativeHomeView!=null)nativeHomeView.setPlaying(playing);
        if(playing)handler.removeCallbacks(progressRunnable);else handler.removeCallbacks(progressRunnable);
        if(playing)handler.post(progressRunnable);
        updatePlaybackNotification(playing);
    }

    private void registerAudioObserver(){
        if(audioObserver!=null)return;
        audioObserver=new ContentObserver(handler){@Override public void onChange(boolean selfChange,Uri uri){handler.removeCallbacks(scanRunnable);handler.postDelayed(scanRunnable,700);}};
        getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,audioObserver);
    }
    private final Runnable scanRunnable=this::scanAudioLibrary;
    private void sendCachedAudioLibrary(){
        String cached=getSharedPreferences("audio_library_cache",MODE_PRIVATE).getString("tracks",null);
        if(cached==null)return;
        try{audioTracks=new JSONArray(cached);audioTrackCount=audioTracks.length();nativeLibraryView.setTracks(audioTracks);nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);}
        catch(Exception ignored){}
    }
    private void scanAudioLibrary(){
        if(!hasAudioPermission())return;
        if(libraryScanInProgress){libraryScanPending=true;return;}
        libraryScanInProgress=true;
        libraryExecutor.execute(()->{
            JSONArray tracks=new JSONArray();Exception failure=null;
            String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.DURATION};
            try(Cursor cursor=getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,projection,MediaStore.Audio.Media.IS_MUSIC+"!=0",null,MediaStore.Audio.Media.DATE_ADDED+" DESC")){
                if(cursor!=null){int id=cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID),title=cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE),artist=cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST),duration=cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                    while(cursor.moveToNext()){Uri uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,cursor.getLong(id));JSONObject item=new JSONObject();
                        item.put("uri",uri.toString());item.put("title",cursor.getString(title)==null?"بدون عنوان":cursor.getString(title));item.put("artist",cursor.getString(artist)==null?"ناشناخته":cursor.getString(artist));item.put("duration",Math.max(0,cursor.getLong(duration)/1000));tracks.put(item);}
                }
            }catch(Exception e){failure=e;}
            final JSONArray result=tracks;final Exception error=failure;
            handler.post(()->{
                libraryScanInProgress=false;
                if(error==null){audioTracks=result;audioTrackCount=result.length();getSharedPreferences("audio_library_cache",MODE_PRIVATE).edit().putString("tracks",result.toString()).apply();nativeLibraryView.setTracks(result);nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);}
                else android.util.Log.w("AYDIN","Audio library scan failed",error);
                if(libraryScanPending){libraryScanPending=false;scanAudioLibrary();}
            });
        });
    }

    private int findTrackIndex(String uri){for(int i=0;i<audioTracks.length();i++){JSONObject o=audioTracks.optJSONObject(i);if(o!=null&&uri.equals(o.optString("uri")))return i;}return -1;}
    private void playTrackAt(int index){
        if(audioTracks.length()==0)return;int n=Math.floorMod(index,audioTracks.length());JSONObject item=audioTracks.optJSONObject(n);if(item==null)return;
        currentTrackIndex=n;playNative(item.optString("uri"),item.optString("title"),item.optString("artist"));showNativePlayer();
    }
    private void playAdjacentTrack(boolean next){
        if(audioTracks.length()==0)return;int index=currentTrackIndex<0?0:currentTrackIndex;
        if(shuffleEnabled&&audioTracks.length()>1){int candidate=index;while(candidate==index)candidate=(int)(Math.random()*audioTracks.length());index=candidate;}
        else index=Math.floorMod(index+(next?1:-1),audioTracks.length());
        playTrackAt(index);
    }
    private void toggleCurrentFavorite(){
        String uri=currentTrackUri();if(uri.isEmpty())return;
        Set<String> favorites=new HashSet<>(getSharedPreferences("native_library_favorites",MODE_PRIVATE).getStringSet("uris",Collections.emptySet()));
        boolean value=!favorites.contains(uri);if(value)favorites.add(uri);else favorites.remove(uri);
        getSharedPreferences("native_library_favorites",MODE_PRIVATE).edit().putStringSet("uris",favorites).apply();
        nativeLibraryView.setFavorite(uri,value);nativePlayerView.setFavorite(value);
    }
    private boolean isCurrentFavorite(){String uri=currentTrackUri();return !uri.isEmpty()&&getSharedPreferences("native_library_favorites",MODE_PRIVATE).getStringSet("uris",Collections.emptySet()).contains(uri);}

    private void requestImportAudio(){
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);picker.addCategory(Intent.CATEGORY_OPENABLE);picker.setType("audio/*");picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(picker,IMPORT_AUDIO_REQUEST);}catch(Exception e){Toast.makeText(this,"انتخاب فایل صوتی ممکن نیست.",Toast.LENGTH_LONG).show();}
    }
    private void persistReadPermission(Uri uri,int flags){if((flags&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&(flags&Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)!=0)try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}}
    private void addImportedTrack(Uri uri){
        String title=uri.getLastPathSegment()==null?"آهنگ واردشده":uri.getLastPathSegment();
        try(Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()){int col=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(col>=0&&c.getString(col)!=null)title=c.getString(col);}}catch(Exception ignored){}
        String value=uri.toString();int existing=findTrackIndex(value);
        if(existing<0){JSONObject item=new JSONObject();try{item.put("uri",value);item.put("title",title);item.put("artist","ناشناخته");item.put("duration",0);audioTracks.put(item);}catch(Exception ignored){}audioTrackCount=audioTracks.length();nativeLibraryView.setTracks(audioTracks);getSharedPreferences("audio_library_cache",MODE_PRIVATE).edit().putString("tracks",audioTracks.toString()).apply();nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);}
        currentTrackIndex=findTrackIndex(value);playNative(value,title,"ناشناخته");showNativePlayer();
    }

    private void shareTrack(String uriText,String title,String artist){
        try{Uri uri=Uri.parse(uriText);Intent send=new Intent(Intent.ACTION_SEND);String mime=getContentResolver().getType(uri);send.setType(mime==null?"audio/*":mime);send.putExtra(Intent.EXTRA_STREAM,uri);send.putExtra(Intent.EXTRA_SUBJECT,title==null?"آهنگ":title);send.putExtra(Intent.EXTRA_TEXT,(title==null?"":title)+" - "+(artist==null?"":artist));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(send,"اشتراک‌گذاری آهنگ"));}
        catch(Exception e){Toast.makeText(this,"اشتراک‌گذاری آهنگ انجام نشد.",Toast.LENGTH_SHORT).show();}
    }
    private void requestDeleteAudio(String uriText){
        try{Uri uri=Uri.parse(uriText);if(Build.VERSION.SDK_INT>=30){android.app.PendingIntent request=MediaStore.createDeleteRequest(getContentResolver(),Collections.singletonList(uri));startIntentSenderForResult(request.getIntentSender(),DELETE_PERMISSION_REQUEST,null,0,0,0);}
            else{int deleted=getContentResolver().delete(uri,null,null);if(deleted>0)scanAudioLibrary();else Toast.makeText(this,"امکان حذف این فایل وجود ندارد.",Toast.LENGTH_LONG).show();}}
        catch(RecoverableSecurityException recoverable){pendingDeleteUri=Uri.parse(uriText);try{startIntentSenderForResult(recoverable.getUserAction().getActionIntent().getIntentSender(),DELETE_PERMISSION_REQUEST,null,0,0,0);}catch(Exception ignored){}}
        catch(Exception e){android.util.Log.e("AYDIN","Audio delete failed",e);Toast.makeText(this,"حذف آهنگ انجام نشد.",Toast.LENGTH_SHORT).show();}
    }

    private void releaseAudioEffects(){
        if(spatializer!=null){try{spatializer.setEnabled(false);spatializer.release();}catch(Exception ignored){}spatializer=null;}
        if(equalizer!=null){try{equalizer.setEnabled(false);equalizer.release();}catch(Exception ignored){}equalizer=null;}
        if(visualizer!=null){try{visualizer.setEnabled(false);visualizer.release();}catch(Exception ignored){}visualizer=null;}
    }
    private void releaseNativePlayer(){
        handler.removeCallbacks(progressRunnable);
        if(nativePlayer!=null){try{nativePlayer.stop();}catch(Exception ignored){}try{nativePlayer.reset();}catch(Exception ignored){}try{nativePlayer.release();}catch(Exception ignored){}nativePlayer=null;}
        releaseAudioEffects();
        if(audioManager!=null)try{if(Build.VERSION.SDK_INT>=26&&audioFocusRequest!=null)audioManager.abandonAudioFocusRequest(audioFocusRequest);else audioManager.abandonAudioFocus(audioFocusListener);}catch(Exception ignored){}
        audioFocusRequest=null;
    }
    private void playNative(String uriText,String title,String artist){
        currentTitle=title==null?"بدون عنوان":title;currentArtist=artist==null?"ناشناخته":artist;
        nativePlayerView.setTrack(currentTitle,currentArtist,0);nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);nativePlayerView.setFavorite(isCurrentFavorite());
        releaseNativePlayer();
        try{
            if(audioManager!=null){if(Build.VERSION.SDK_INT>=26){audioFocusRequest=new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setOnAudioFocusChangeListener(audioFocusListener).build();audioManager.requestAudioFocus(audioFocusRequest);}else audioManager.requestAudioFocus(audioFocusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);}
            nativePlayer=new MediaPlayer();nativePlayer.setWakeMode(this,android.os.PowerManager.PARTIAL_WAKE_LOCK);
            nativePlayer.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            nativePlayer.setVolume(playerVolume,playerVolume);nativePlayer.setDataSource(this,Uri.parse(uriText));
            nativePlayer.setOnPreparedListener(mp->{try{mp.setVolume(playerVolume,playerVolume);mp.start();nativePlayerView.setTrack(currentTitle,currentArtist,mp.getDuration());nativePlayerView.setPlaying(true);nativeHomeView.setTrack(currentTitle,currentArtist,audioTrackCount);nativeHomeView.setPlaying(true);applySpatialEffect();applyEqualizer();startVisualizer();updatePlaybackNotification(true);handler.post(progressRunnable);}catch(Exception e){android.util.Log.e("AYDIN","Audio start failed",e);Toast.makeText(this,"پخش این فایل ممکن نیست.",Toast.LENGTH_SHORT).show();releaseNativePlayer();}});
            nativePlayer.setOnCompletionListener(mp->{nativePlayerView.setPlaying(false);nativePlayerView.setProgress(mp.getDuration(),mp.getDuration());nativeHomeView.setPlaying(false);handler.removeCallbacks(progressRunnable);updatePlaybackNotification(false);if(repeatOne)playTrackAt(currentTrackIndex);else playAdjacentTrack(true);});
            nativePlayer.setOnErrorListener((mp,what,extra)->{handler.removeCallbacks(progressRunnable);nativePlayerView.setPlaying(false);nativeHomeView.setPlaying(false);Toast.makeText(this,"خطا در پخش فایل صوتی.",Toast.LENGTH_SHORT).show();return true;});
            nativePlayer.prepareAsync();
        }catch(Exception e){android.util.Log.e("AYDIN","Could not prepare audio",e);Toast.makeText(this,"بازکردن آهنگ ممکن نیست.",Toast.LENGTH_SHORT).show();releaseNativePlayer();}
    }

    private final Runnable progressRunnable=new Runnable(){@Override public void run(){if(nativePlayer!=null&&isPlaying()){try{int pos=nativePlayer.getCurrentPosition(),duration=nativePlayer.getDuration();nativePlayerView.setProgress(pos,duration);handler.postDelayed(this,500);}catch(IllegalStateException ignored){}}}};
    private void setPlayerVolume(float value){playerVolume=Math.max(0f,Math.min(1f,value));getSharedPreferences("native_audio_settings",MODE_PRIVATE).edit().putInt("volume",Math.round(playerVolume*100)).apply();if(nativePlayer!=null)nativePlayer.setVolume(playerVolume,playerVolume);}
    private void setEqualizerValues(int bass,int mid,int treble){bassDb=Math.max(-10,Math.min(12,bass));midDb=Math.max(-10,Math.min(12,mid));trebleDb=Math.max(-10,Math.min(12,treble));getSharedPreferences("native_audio_settings",MODE_PRIVATE).edit().putInt("bass",bassDb).putInt("mid",midDb).putInt("treble",trebleDb).apply();applyEqualizer();}
    private void setSpatialMode(String mode){spatialMode=mode==null?"off":mode;getSharedPreferences("native_audio_settings",MODE_PRIVATE).edit().putString("spatial",spatialMode).apply();applySpatialEffect();}
    private void applySpatialEffect(){
        if(nativePlayer==null)return;try{if(spatializer!=null){spatializer.setEnabled(false);spatializer.release();spatializer=null;}if(!"off".equals(spatialMode)){spatializer=new Virtualizer(0,nativePlayer.getAudioSessionId());if(spatializer.getStrengthSupported())spatializer.setStrength((short)spatialStrength);spatializer.setEnabled(true);}}catch(Exception e){android.util.Log.w("AYDIN","Spatial effect unavailable",e);spatializer=null;}
    }
    private void applyEqualizer(){
        if(nativePlayer==null)return;try{if(equalizer!=null){equalizer.setEnabled(false);equalizer.release();equalizer=null;}equalizer=new Equalizer(0,nativePlayer.getAudioSessionId());short bands=equalizer.getNumberOfBands();if(bands>0){short[] range=equalizer.getBandLevelRange();for(short band=0;band<bands;band++){int center=equalizer.getCenterFreq(band)/1000;int db=center<=250?bassDb:(center<=2500?midDb:trebleDb);equalizer.setBandLevel(band,(short)Math.max(range[0],Math.min(range[1],db*100)));}}equalizer.setEnabled(true);}catch(Exception e){android.util.Log.w("AYDIN","Equalizer unavailable",e);equalizer=null;}
    }
    private void startVisualizer(){
        if(nativePlayer==null||!isPlaying())return;
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},VISUALIZER_PERMISSION_REQUEST);return;}
        try{if(visualizer!=null){visualizer.setEnabled(false);visualizer.release();}visualizer=new Visualizer(nativePlayer.getAudioSessionId());visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener(){
                @Override public void onWaveFormDataCapture(Visualizer v,byte[] waveform,int samplingRate){}
                @Override public void onFftDataCapture(Visualizer v,byte[] fft,int samplingRate){int[] levels=new int[12];for(int i=0;i<levels.length;i++){int start=2+i*Math.max(1,(fft.length-2)/levels.length);double sum=0;for(int j=start;j<Math.min(fft.length,start+Math.max(1,(fft.length-2)/levels.length));j+=2){int re=fft[j],im=j+1<fft.length?fft[j+1]:0;sum+=Math.sqrt(re*re+im*im);}levels[i]=(int)Math.max(0,Math.min(100,sum/5));}if(nativePlayerView!=null)nativePlayerView.post(()->nativePlayerView.setSpectrum(levels));}
            },Visualizer.getMaxCaptureRate()/2,false,true);visualizer.setEnabled(true);
        }catch(Exception e){android.util.Log.w("AYDIN","Visualizer unavailable",e);if(visualizer!=null){try{visualizer.release();}catch(Exception ignored){}visualizer=null;}}
    }

    private void updatePlaybackNotification(boolean playing){
        if(nativePlayer==null)return;try{Intent intent=new Intent(this,PlaybackNotificationService.class);intent.setAction(PlaybackNotificationService.ACTION_UPDATE);intent.putExtra(PlaybackNotificationService.EXTRA_TITLE,currentTitle);intent.putExtra(PlaybackNotificationService.EXTRA_ARTIST,currentArtist);intent.putExtra(PlaybackNotificationService.EXTRA_PLAYING,playing);
            try{intent.putExtra(PlaybackNotificationService.EXTRA_POSITION,nativePlayer.getCurrentPosition());intent.putExtra(PlaybackNotificationService.EXTRA_DURATION,nativePlayer.getDuration());}catch(IllegalStateException ignored){intent.putExtra(PlaybackNotificationService.EXTRA_POSITION,0);intent.putExtra(PlaybackNotificationService.EXTRA_DURATION,0);}
            if(Build.VERSION.SDK_INT>=26)startForegroundService(intent);else startService(intent);
        }catch(RuntimeException e){android.util.Log.e("AYDIN","Could not update media notification",e);}
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==DELETE_PERMISSION_REQUEST){if(resultCode==RESULT_OK&&pendingDeleteUri!=null&&Build.VERSION.SDK_INT==29)try{getContentResolver().delete(pendingDeleteUri,null,null);}catch(Exception ignored){}pendingDeleteUri=null;if(resultCode==RESULT_OK)scanAudioLibrary();return;}
        if(requestCode==IMPORT_AUDIO_REQUEST&&resultCode==RESULT_OK&&data!=null){
            if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++){Uri uri=data.getClipData().getItemAt(i).getUri();persistReadPermission(uri,data.getFlags());addImportedTrack(uri);}}
            else if(data.getData()!=null){Uri uri=data.getData();persistReadPermission(uri,data.getFlags());addImportedTrack(uri);}
        }
    }

    @Override public void onBackPressed(){
        if(nativeHomeView.getVisibility()==View.VISIBLE){super.onBackPressed();return;}
        if(nativeSettingsView.getVisibility()==View.VISIBLE||nativeLibraryView.getVisibility()==View.VISIBLE){showNativeHome();return;}
        if(nativePlayerView.getVisibility()==View.VISIBLE){showNativeHome();return;}
        super.onBackPressed();
    }
    @Override protected void onDestroy(){
        releaseNativePlayer();libraryExecutor.shutdownNow();
        if(audioObserver!=null)getContentResolver().unregisterContentObserver(audioObserver);
        try{unregisterReceiver(mediaControlReceiver);}catch(Exception ignored){}
        handler.removeCallbacksAndMessages(null);super.onDestroy();
    }
}
