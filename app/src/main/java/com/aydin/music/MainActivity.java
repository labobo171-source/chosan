package com.aydin.music;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.media3.common.util.UnstableApi;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

@UnstableApi
public class MainActivity extends android.app.Activity {
    private static final int REQ_AUDIO = 41;
    private final List<Track> tracks = new ArrayList<>();
    private final List<Integer> favorites = new ArrayList<>();
    private LinearLayout root, listPanel;
    private TextView title, artist, time, status;
    private SpectrumView spectrum;
    private TextView playButton, repeatButton, shuffleButton, likeButton;
    private MediaController controller;
    private ListenableFuture<MediaController> controllerFuture;
    private int current = 0;
    private boolean repeatAll = true, shuffle = false;
    private int cyan = Color.rgb(25,230,255), purple = Color.rgb(184,77,255);
    private static class Track {
        long id; String name, artist; Uri uri;
        Track(long i, String n, String a, Uri u) { id=i; name=n; artist=a; uri=u; }
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(5,8,20));
        getWindow().setNavigationBarColor(Color.rgb(5,8,20));
        buildUi();
        requestAudioPermission();
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(6));
        root.setBackgroundColor(Color.rgb(3, 6, 19));
        setContentView(root);

        LinearLayout header = row();
        TextView brand = text("AYDIN", 29, cyan);
        brand.setGravity(Gravity.CENTER);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(brand, new LinearLayout.LayoutParams(0, dp(48), 1));
        TextView settings = text("⚙", 25, Color.WHITE);
        settings.setGravity(Gravity.CENTER);
        header.addView(settings, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(header);
        TextView subtitle = text("Music Player", 13, Color.LTGRAY);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(22)));

        View topGap = new View(this);
        root.addView(topGap, new LinearLayout.LayoutParams(1, 0, .35f));

        TextView disc = text("♫", 82, Color.WHITE);
        disc.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable discBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{0xff21105f, 0xff123c86, 0xff050b24});
        discBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        discBg.setStroke(dp(4), cyan);
        disc.setBackground(discBg);
        LinearLayout.LayoutParams discParams = new LinearLayout.LayoutParams(dp(226), dp(226));
        discParams.gravity = Gravity.CENTER;
        root.addView(disc, discParams);

        spectrum = new SpectrumView(this);
        LinearLayout.LayoutParams spectrumParams = new LinearLayout.LayoutParams(-1, dp(82));
        spectrumParams.topMargin = dp(8);
        root.addView(spectrum, spectrumParams);

        title = text("هیچ آهنگی انتخاب نشده", 22, Color.WHITE);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(34)));
        artist = text("کتابخانه را برای انتخاب آهنگ باز کنید", 14, Color.LTGRAY);
        artist.setGravity(Gravity.CENTER);
        root.addView(artist, new LinearLayout.LayoutParams(-1, dp(25)));

        android.widget.SeekBar seek = new android.widget.SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(cyan));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(cyan));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff34205f));
        root.addView(seek, new LinearLayout.LayoutParams(-1, dp(34)));
        LinearLayout times = row();
        TextView elapsed = text("00:00", 12, Color.WHITE);
        TextView duration = text("00:00", 12, Color.WHITE);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, dp(22), 1));
        duration.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        times.addView(duration, new LinearLayout.LayoutParams(0, dp(22), 1));
        root.addView(times);

        LinearLayout quick = row();
        addIcon(quick, "♧", v -> shareCurrent());
        addIcon(quick, "♡", v -> toggleFavorite());
        addIcon(quick, "▤", v -> deleteCurrent());
        root.addView(quick, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout transport = row();
        shuffleButton = addIcon(transport, "⇄", v -> {
            shuffle = !shuffle;
            shuffleButton.setTextColor(shuffle ? cyan : Color.WHITE);
        });
        addIcon(transport, "|◀", v -> previous());
        playButton = addIcon(transport, "Ⅱ", v -> togglePlay());
        addIcon(transport, "▶|", v -> next());
        repeatButton = addIcon(transport, "↻", v -> {
            repeatAll = !repeatAll;
            repeatButton.setTextColor(repeatAll ? cyan : Color.WHITE);
        });
        root.addView(transport, new LinearLayout.LayoutParams(-1, dp(62)));

        LinearLayout fx = row();
        addEffect(fx, "◖))", "3D Speakers");
        addEffect(fx, "◎", "3D Surround");
        addEffect(fx, "▥", "Treble Boost");
        root.addView(fx, new LinearLayout.LayoutParams(-1, dp(82)));

        View bottomGap = new View(this);
        root.addView(bottomGap, new LinearLayout.LayoutParams(1, 0, .25f));
        LinearLayout nav = row();
        addNav(nav, "⌂", "خانه", true, v -> buildUi());
        addNav(nav, "♫", "کتابخانه", false, v -> showLibrary());
        addNav(nav, "♡", "علاقه‌مندی", false, v -> showFavorites());
        addNav(nav, "☷", "افکت‌ها", false, v -> showFxInfo("افکت‌های صوتی"));
        addNav(nav, "⚙", "تنظیمات", false, v -> showFxInfo("تنظیمات"));
        root.addView(nav, new LinearLayout.LayoutParams(-1, dp(58)));
    }

    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }

    private TextView addIcon(LinearLayout parent, String symbol, View.OnClickListener action) {
        TextView v = text(symbol, 27, Color.WHITE);
        v.setGravity(Gravity.CENTER);
        v.setOnClickListener(action);
        parent.addView(v, new LinearLayout.LayoutParams(0, -1, 1));
        return v;
    }

    private void addEffect(LinearLayout parent, String symbol, String label) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        TextView icon = text(symbol, 25, cyan);
        icon.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(dp(1), cyan);
        icon.setBackground(ring);
        item.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView caption = text(label, 11, Color.WHITE);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption, new LinearLayout.LayoutParams(-1, dp(25)));
        item.setOnClickListener(v -> showFxInfo(label));
        parent.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void addNav(LinearLayout parent, String symbol, String label, boolean selected, View.OnClickListener action) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        TextView icon = text(symbol, 23, selected ? cyan : Color.LTGRAY);
        icon.setGravity(Gravity.CENTER);
        item.addView(icon, new LinearLayout.LayoutParams(-1, dp(32)));
        TextView caption = text(label, 10, selected ? cyan : Color.LTGRAY);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption);
        item.setOnClickListener(action);
        parent.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void showFavorites() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        String[] names = new String[favorites.size()];
        for (int i = 0; i < favorites.size(); i++) {
            int ix = favorites.get(i);
            names[i] = ix >= 0 && ix < tracks.size() ? tracks.get(ix).name : "آهنگ";
        }
        b.setTitle("علاقه‌مندی‌ها").setItems(names, (d, which) -> {
            int ix = favorites.get(which);
            if (ix >= 0 && ix < tracks.size()) playTrack(ix, true);
        }).setNegativeButton("بستن", null).show();
    }

    private TextView text(String s,int size,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.CENTER_VERTICAL); return t;
    }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this); l.setGravity(Gravity.CENTER); l.setOrientation(LinearLayout.HORIZONTAL); return l;
    }
    private Button addButton(LinearLayout parent,String label,View.OnClickListener click) {
        Button b=new Button(this); b.setText(label); b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(13,31,62)));
        b.setOnClickListener(click); parent.addView(b,new LinearLayout.LayoutParams(0,54,1)); return b;
    }
    private void requestAudioPermission() {
        String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;
        boolean audio=ContextCompat.checkSelfPermission(this,p)==PackageManager.PERMISSION_GRANTED;
        boolean record=ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
        if(audio) connectAndScan();
        if(record && spectrum!=null) spectrum.start();
        if(!audio || !record) ActivityCompat.requestPermissions(this,new String[]{p,Manifest.permission.RECORD_AUDIO},REQ_AUDIO);
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g) {
        super.onRequestPermissionsResult(r,p,g);
        if(r==REQ_AUDIO && g.length>0 && g[0]==PackageManager.PERMISSION_GRANTED) connectAndScan();
        else if(r==REQ_AUDIO) status.setText("برای اسکن آهنگ‌ها اجازه دسترسی به فایل‌های صوتی لازم است.");
        if(r==REQ_AUDIO && ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED && spectrum!=null) spectrum.start();
    }
    private void connectAndScan() {
        SessionToken token=new SessionToken(this,new android.content.ComponentName(this,PlaybackService.class));
        controllerFuture=new MediaController.Builder(this,token).buildAsync();
        controllerFuture.addListener(()->{
            try { controller=controllerFuture.get(); scanMusic(); }
            catch(ExecutionException|InterruptedException e){status.setText("اتصال پخش‌کننده ناموفق بود: "+e.getMessage());}
        }, ContextCompat.getMainExecutor(this));
    }
    private void scanMusic() {
        if(ContextCompat.checkSelfPermission(this,Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)return;
        tracks.clear();
        Uri collection=Build.VERSION.SDK_INT>=29?MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST};
        String selection=MediaStore.Audio.Media.IS_MUSIC+" != 0";
        try(Cursor c=getContentResolver().query(collection,projection,selection,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){
            if(c!=null)while(c.moveToNext()){
                long id=c.getLong(0); String n=c.getString(1); String a=c.getString(2);
                Uri u=ContentUris.withAppendedId(collection,id); tracks.add(new Track(id,n==null?"Unknown":n,a==null?"Unknown artist":a,u));
            }
        } catch(Exception e){status.setText("خطا در خواندن کتابخانه: "+e.getMessage());}
        status.setText(tracks.size()+" آهنگ پیدا شد");
        if(controller!=null && !tracks.isEmpty() && controller.getMediaItemCount()==0) playTrack(0,false);
    }
    private void playTrack(int index,boolean auto) {
        if(controller==null||tracks.isEmpty())return;
        current=Math.max(0,Math.min(index,tracks.size()-1));
        List<MediaItem> items=new ArrayList<>();
        for(Track t:tracks) {
            MediaMetadata md=new MediaMetadata.Builder().setTitle(t.name).setArtist(t.artist).build();
            items.add(new MediaItem.Builder().setUri(t.uri).setMediaMetadata(md).build());
        }
        controller.setMediaItems(items,current,0); controller.prepare();
        if(auto)controller.play();
        updateTrackInfo();
    }
    private void updateTrackInfo() {
        if(tracks.isEmpty())return;
        Track t=tracks.get(current); title.setText(t.name); artist.setText(t.artist);

    }
    private void togglePlay() {
        if(controller==null)return;
        if(controller.getMediaItemCount()==0) { if(!tracks.isEmpty())playTrack(0,true); else showLibrary(); return; }
        if(controller.isPlaying())controller.pause(); else { if(controller.getCurrentMediaItem()==null)playTrack(current,true); else controller.play(); }
        playButton.setText(controller.isPlaying()?"Ⅱ":"▶");
    }
    private void next() {
        if(tracks.isEmpty())return;
        int n=shuffle?(int)(Math.random()*tracks.size()):(current+1)%tracks.size();
        playTrack(n,true);
    }
    private void previous() { if(tracks.isEmpty())return; playTrack((current-1+tracks.size())%tracks.size(),true); }
    private void toggleFavorite() {
        if(tracks.isEmpty())return;
        if(favorites.contains(current))favorites.remove((Integer)current);else favorites.add(current);
        updateTrackInfo();
    }
    private void shareCurrent() {
        if(tracks.isEmpty())return;
        Intent i=new Intent(Intent.ACTION_SEND);i.setType("audio/*");i.putExtra(Intent.EXTRA_STREAM,tracks.get(current).uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"اشتراک‌گذاری آهنگ"));
    }
    private void deleteCurrent() {
        if(tracks.isEmpty())return;
        Track t=tracks.get(current);
        new AlertDialog.Builder(this).setTitle("حذف آهنگ").setMessage("آیا می‌خواهید این فایل از حافظه حذف شود؟")
          .setNegativeButton("لغو",null).setPositiveButton("حذف",(d,w)->{
            try {
                if(Build.VERSION.SDK_INT>=30) {
                    android.app.PendingIntent pi=MediaStore.createDeleteRequest(getContentResolver(),java.util.Collections.singletonList(t.uri));
                    startIntentSenderForResult(pi.getIntentSender(),71,null,0,0,0);
                } else {
                    int count=getContentResolver().delete(t.uri,null,null);
                    if(count>0){scanMusic();Toast.makeText(this,"حذف شد",Toast.LENGTH_SHORT).show();}
                }
            } catch(Exception e){Toast.makeText(this,"حذف انجام نشد: "+e.getMessage(),Toast.LENGTH_LONG).show();}
          }).show();
    }
    @Override protected void onActivityResult(int req,int result,Intent data) {
        super.onActivityResult(req,result,data); if(req==71&&result==RESULT_OK)scanMusic();
    }
    private void showLibrary() {
        if(tracks.isEmpty()) scanMusic();
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        LinearLayout panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(18,12,18,12); panel.setBackgroundColor(Color.rgb(5,8,20));
        TextView heading=text("کتابخانه موسیقی",21,cyan); heading.setGravity(Gravity.CENTER); panel.addView(heading,new LinearLayout.LayoutParams(-1,48));
        EditText search=new EditText(this); search.setSingleLine(true); search.setHint("جست‌وجوی آهنگ یا خواننده"); search.setTextColor(Color.WHITE); search.setHintTextColor(Color.LTGRAY); panel.addView(search);
        ScrollView scroll=new ScrollView(this); LinearLayout rows=new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL); scroll.addView(rows); panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Runnable refresh=()->{ rows.removeAllViews(); String q=search.getText().toString().toLowerCase(java.util.Locale.ROOT);
          for(int i=0;i<tracks.size();i++){ final int index=i; Track t=tracks.get(i); if(!t.name.toLowerCase(java.util.Locale.ROOT).contains(q)&&!t.artist.toLowerCase(java.util.Locale.ROOT).contains(q))continue;
            LinearLayout item=row(); TextView name=text(t.name+" — "+t.artist,14,Color.WHITE); name.setOnClickListener(v->{playTrack(index,true);dialog.dismiss();}); item.addView(name,new LinearLayout.LayoutParams(0,60,1));
            Button share=smallAction("↗"); share.setOnClickListener(v->shareTrack(index)); item.addView(share);
            Button fav=smallAction(favorites.contains(index)?"♥":"♡"); fav.setOnClickListener(v->{if(favorites.contains(index))favorites.remove((Integer)index);else favorites.add(index);fav.setText(favorites.contains(index)?"♥":"♡");}); item.addView(fav);
            Button del=smallAction("⌫"); del.setOnClickListener(v->deleteTrack(index)); item.addView(del); rows.addView(item);
          } };
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){refresh.run();} public void afterTextChanged(android.text.Editable e){}});
        refresh.run(); dialog.setView(panel); dialog.setButton(AlertDialog.BUTTON_NEGATIVE,"بستن",(d,w)->{}); dialog.show();
        dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.96),(int)(getResources().getDisplayMetrics().heightPixels*.82));
    }
    private Button smallAction(String label){ Button b=new Button(this); b.setText(label); b.setTextColor(Color.WHITE); b.setTextSize(17); b.setMinWidth(42); b.setPadding(0,0,0,0); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(13,31,62))); return b; }
    private void shareTrack(int index){ Track t=tracks.get(index); Intent i=new Intent(Intent.ACTION_SEND); i.setType("audio/*"); i.putExtra(Intent.EXTRA_STREAM,t.uri); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(Intent.createChooser(i,"اشتراک‌گذاری آهنگ")); }
    private void deleteTrack(int index){ Track t=tracks.get(index); new AlertDialog.Builder(this).setTitle("حذف آهنگ").setMessage("فایل از حافظه حذف شود؟").setNegativeButton("لغو",null).setPositiveButton("حذف",(d,w)->{ try { if(Build.VERSION.SDK_INT>=30){ android.app.PendingIntent pi=MediaStore.createDeleteRequest(getContentResolver(),java.util.Collections.singletonList(t.uri)); startIntentSenderForResult(pi.getIntentSender(),71,null,0,0,0); } else { if(getContentResolver().delete(t.uri,null,null)>0)scanMusic(); } } catch(Exception e){Toast.makeText(this,"حذف انجام نشد: "+e.getMessage(),Toast.LENGTH_LONG).show();} }).show(); }
    private void showFxInfo(String fx) {
        new AlertDialog.Builder(this).setTitle(fx).setMessage("اعمال این افکت به پشتیبانی سخت‌افزار و نسخه اندروید وابسته است. در این نسخه کنترل امن افکت در حال آماده‌سازی است؛ از تقویت بیش از حد برای جلوگیری از اعوجاج و آسیب شنوایی استفاده نمی‌شود.").setPositiveButton("متوجه شدم",null).show();
    }
    @Override protected void onDestroy() {
        if(controllerFuture!=null)MediaController.releaseFuture(controllerFuture);
        if(spectrum!=null) spectrum.stop();
        super.onDestroy();
    }
}
