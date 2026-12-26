package com.chosan.app;

import android.Manifest;
import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.Virtualizer;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.View;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int FILE_CHOOSER_REQUEST = 4102, AUDIO_PERMISSION_REQUEST = 4103, NOTIFICATION_PERMISSION_REQUEST = 4104, DELETE_PERMISSION_REQUEST = 4110;
    private WebView webView;
    private NativePlayerView nativePlayerView;
    private NativeLibraryView nativeLibraryView;
    private NativeSettingsView nativeSettingsView;
    private NativeHomeView nativeHomeView;
    private int audioTrackCount = 0;
    private Uri pendingDeleteUri;
    private FrameLayout rootLayout;
    private ValueCallback<Uri[]> filePathCallback;
    private ContentObserver audioObserver;
    private MediaPlayer nativePlayer;
    private Virtualizer spatializer;
    private Equalizer equalizer;
    private Visualizer visualizer;
    private static final int VISUALIZER_PERMISSION_REQUEST = 4105;
    private AudioManager audioManager;
    private android.media.AudioFocusRequest audioFocusRequest;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService libraryExecutor = Executors.newSingleThreadExecutor();
    private boolean libraryScanInProgress = false;
    private boolean libraryScanPending = false;
    private boolean pageReady = false;
    private float playerVolume = 1f;
    private final AudioManager.OnAudioFocusChangeListener audioFocusListener = change -> {
        if (nativePlayer == null) return;
        try {
            if (change == AudioManager.AUDIOFOCUS_GAIN) nativePlayer.setVolume(playerVolume, playerVolume);
            else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) nativePlayer.setVolume(0.25f, 0.25f);
            else if (change < 0) nativePlayer.setVolume(0f, 0f);
        } catch (Exception ignored) {}
    };
    private String currentTitle = "AYDIN Music Player", currentArtist = "در حال پخش";
    private final BroadcastReceiver mediaControlReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String command = intent.getStringExtra("command");
            if ("play".equals(command)) { if (nativePlayer != null) try { nativePlayer.start(); startVisualizer(); updatePlaybackNotification(true); if (nativePlayerView != null) nativePlayerView.setPlaying(true); if (nativeHomeView != null) nativeHomeView.setPlaying(true); handler.post(progressRunnable); } catch (Exception ignored) {} }
            else if ("pause".equals(command)) { if (nativePlayer != null && nativePlayer.isPlaying()) nativePlayer.pause();
            if (visualizer != null) try { visualizer.setEnabled(false); } catch (Exception ignored) {} updatePlaybackNotification(false); handler.removeCallbacks(progressRunnable); if (nativePlayerView != null) nativePlayerView.setPlaying(false); if (nativeHomeView != null) nativeHomeView.setPlaying(false); }
            else if ("next".equals(command)) runJs("document.getElementById('nextBtn').click();");
            else if ("previous".equals(command)) runJs("document.getElementById('prevBtn').click();");
            else if ("seek".equals(command)) {
                if (nativePlayer != null) try {
                    long requested = intent.getLongExtra(PlaybackNotificationService.EXTRA_SEEK_POSITION, 0);
                    int target = (int)Math.max(0, Math.min((long)safeDuration(), requested));
                    nativePlayer.seekTo(target);
                    updatePlaybackNotification(nativePlayer.isPlaying());
                    if (nativePlayerView != null) nativePlayerView.setProgress(target, safeDuration());
                } catch (IllegalStateException ignored) {}
            }
        }
    };

    private String audioPermission() { return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE; }
    private boolean hasAudioPermission() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(true);
        webView.addJavascriptInterface(new ShareBridge(), "AndroidShare");
        webView.addJavascriptInterface(new MediaBridge(), "AndroidMedia");
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageReady = true;
                showNativeHome();
                runJs("(function(){var logo=document.querySelector('.glow-title');if(logo){logo.title='برای بازکردن پخش‌کننده Native دوبار لمس کنید';logo.addEventListener('dblclick',function(){if(window.AndroidMedia)AndroidMedia.openNativePlayer();});}})();");
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("audio/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(intent, FILE_CHOOSER_REQUEST); return true; }
                catch (Exception e) { filePathCallback = null; return false; }
            }
        });
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        rootLayout = new FrameLayout(this);
        nativePlayerView = new NativePlayerView(this);
        nativePlayerView.setVisibility(View.GONE);
        nativePlayerView.setActions(action -> handleNativePlayerAction(action));
        nativePlayerView.setSeekActions(position -> { if (nativePlayer != null) try { nativePlayer.seekTo(position); } catch (IllegalStateException ignored) {} });
        nativeLibraryView = new NativeLibraryView(this);
        nativeLibraryView.setCallbacks(new NativeLibraryView.Callbacks() {
            @Override public void onBack() { showNativePlayer(); }
            @Override public void onTrackSelected(String uri, String title, String artist) { showNativePlayer(); playNative(uri, title, artist); }
            @Override public void onShare(String uri, String title, String artist) { new ShareBridge().shareTrack(uri, title, artist); }
            @Override public void onDelete(String uri, String title) { requestDeleteAudio(uri); }
            @Override public void onFavoriteChanged(String uri, boolean favorite) { runJs("window.onNativeFavoriteChanged && window.onNativeFavoriteChanged(" + JSONObject.quote(uri) + "," + favorite + ");"); }
        });
        nativeLibraryView.setVisibility(View.GONE);
        nativeSettingsView = new NativeSettingsView(this);
        android.content.SharedPreferences audioPrefs = getSharedPreferences("native_audio_settings", MODE_PRIVATE);
        bassDb = audioPrefs.getInt("bass", 4);
        midDb = audioPrefs.getInt("mid", 1);
        trebleDb = audioPrefs.getInt("treble", 6);
        playerVolume = audioPrefs.getInt("volume", 80) / 100f;
        spatialMode = audioPrefs.getString("spatial", "speakers");
        nativeSettingsView.setCallbacks(new NativeSettingsView.Callbacks() {
            @Override public void onBack() { showNativePlayer(); }
            @Override public void onEqualizer(int bass, int mid, int treble) { new MediaBridge().setEqualizer(bass, mid, treble); }
            @Override public void onVolume(int volume) { new MediaBridge().setVolume(volume / 100f); }
            @Override public void onSpatial(String mode) { new MediaBridge().setSpatialEffect(mode, 1000); }
        });
        nativeSettingsView.setVisibility(View.GONE);
        nativeHomeView = new NativeHomeView(this);
        nativeHomeView.setCallbacks(new NativeHomeView.Callbacks() {
            @Override public void onPlayer() { showNativePlayer(); }
            @Override public void onPlay() { handleNativePlayerAction("play"); }
            @Override public void onLibrary() { showNativeLibrary(false); }
            @Override public void onFavorites() { showNativeLibrary(true); }
            @Override public void onSettings() { showNativeSettings(); }
            @Override public void onImport() {
                webView.setVisibility(View.VISIBLE);
                nativeHomeView.setVisibility(View.GONE);
                runJs("document.getElementById('audioFileInput').click();");
            }
        });
        rootLayout.addView(webView, new FrameLayout.LayoutParams(-1, -1));
        rootLayout.addView(nativePlayerView, new FrameLayout.LayoutParams(-1, -1));
        rootLayout.addView(nativeLibraryView, new FrameLayout.LayoutParams(-1, -1));
        rootLayout.addView(nativeSettingsView, new FrameLayout.LayoutParams(-1, -1));
        rootLayout.addView(nativeHomeView, new FrameLayout.LayoutParams(-1, -1));
        setContentView(rootLayout);
        webView.setVisibility(View.GONE);
        IntentFilter mediaFilter = new IntentFilter(PlaybackNotificationService.ACTION_CONTROL);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mediaControlReceiver, mediaFilter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(mediaControlReceiver, mediaFilter);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION_REQUEST);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onResume() {
        super.onResume();
        if (webView != null && pageReady && hasAudioPermission()) handler.postDelayed(this::scanAudioLibrary, 250);
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) return;
        if (requestCode == VISUALIZER_PERMISSION_REQUEST) { if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) startVisualizer(); return; }
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (hasAudioPermission()) { registerAudioObserver(); scanAudioLibrary(); }
            else runJs("window.onAndroidAudioPermission && window.onAndroidAudioPermission(false);");
        }
    }
    private void showNativeHome() {
        if (nativeHomeView == null || rootLayout == null) return;
        webView.setVisibility(View.GONE);
        nativePlayerView.setVisibility(View.GONE);
        nativeLibraryView.setVisibility(View.GONE);
        nativeSettingsView.setVisibility(View.GONE);
        nativeHomeView.setTrack(currentTitle, currentArtist, audioTrackCount);
        nativeHomeView.setPlaying(nativePlayer != null && nativePlayer.isPlaying());
        nativeHomeView.setVisibility(View.VISIBLE);
        nativeHomeView.bringToFront();
    }
    private void showNativePlayer() {
        if (nativePlayerView == null || rootLayout == null) return;
        nativePlayerView.setTrack(currentTitle, currentArtist, safeDuration());
        nativePlayerView.setPlaying(nativePlayer != null && nativePlayer.isPlaying());
        webView.setVisibility(View.GONE);
        nativeHomeView.setVisibility(View.GONE);
        nativeLibraryView.setVisibility(View.GONE);
        nativeSettingsView.setVisibility(View.GONE);
        nativePlayerView.setVisibility(View.VISIBLE);
        nativePlayerView.bringToFront();
    }
    private int safeDuration() {
        try { return nativePlayer == null ? 0 : nativePlayer.getDuration(); }
        catch (IllegalStateException ignored) { return 0; }
    }
    private void showNativeLibrary(boolean favoritesOnly) {
        if (nativeLibraryView == null || rootLayout == null) return;
        webView.setVisibility(View.GONE);
        nativeHomeView.setVisibility(View.GONE);
        nativePlayerView.setVisibility(View.GONE);
        nativeSettingsView.setVisibility(View.GONE);
        nativeLibraryView.setVisibility(View.VISIBLE);
        nativeLibraryView.bringToFront();
        nativeLibraryView.showFavorites(favoritesOnly);
    }
    private void showNativeSettings() {
        if (nativeSettingsView == null || rootLayout == null) return;
        webView.setVisibility(View.GONE);
        nativeHomeView.setVisibility(View.GONE);
        nativePlayerView.setVisibility(View.GONE);
        nativeLibraryView.setVisibility(View.GONE);
        nativeSettingsView.setVisibility(View.VISIBLE);
        nativeSettingsView.bringToFront();
    }
    private void hideNativePlayer() {
        if (nativePlayerView == null || webView == null) return;
        nativePlayerView.setVisibility(View.GONE);
        if (nativeLibraryView != null) nativeLibraryView.setVisibility(View.GONE);
        if (nativeSettingsView != null) nativeSettingsView.setVisibility(View.GONE);
        if (nativeHomeView != null) nativeHomeView.setVisibility(View.GONE);
        webView.setVisibility(View.VISIBLE);
    }
    private void handleNativePlayerAction(String action) {
        if ("play".equals(action)) {
            if (nativePlayer == null) runJs("document.getElementById('playPauseBtn').click();");
            else if (nativePlayer.isPlaying()) {
                try { nativePlayer.pause(); } catch (Exception ignored) {}
                updatePlaybackNotification(false);
                handler.removeCallbacks(progressRunnable);
                nativePlayerView.setPlaying(false);
                if (nativeHomeView != null) nativeHomeView.setPlaying(false);
            } else {
                try { nativePlayer.start(); startVisualizer(); updatePlaybackNotification(true); if (nativePlayerView != null) nativePlayerView.setPlaying(true); if (nativeHomeView != null) nativeHomeView.setPlaying(true); handler.post(progressRunnable); }
                catch (Exception ignored) {}
                nativePlayerView.setPlaying(true);
            }
        } else if ("previous".equals(action)) runJs("document.getElementById('prevBtn').click();");
        else if ("next".equals(action)) runJs("document.getElementById('nextBtn').click();");
        else if ("shuffle".equals(action)) runJs("document.getElementById('shuffleBtn').click();");
        else if ("favorite".equals(action)) runJs("var f=document.getElementById('favBtn');if(f)f.click();");
        else if ("speakers".equals(action)) runJs("document.getElementById('fxSpeakers').click();");
        else if ("surround".equals(action)) runJs("document.getElementById('fxSurround').click();");
        else if ("equalizer".equals(action) || "settings".equals(action)) showNativeSettings();
        else if ("library".equals(action) || "favorites".equals(action)) showNativeLibrary("favorites".equals(action));
        else if ("home".equals(action)) showNativeHome();
    }
    private void requestDeleteAudio(String uriText) {
        try {
            Uri uri = Uri.parse(uriText);
            if (Build.VERSION.SDK_INT >= 30) {
                android.app.PendingIntent request = MediaStore.createDeleteRequest(getContentResolver(), Collections.singletonList(uri));
                startIntentSenderForResult(request.getIntentSender(), DELETE_PERMISSION_REQUEST, null, 0, 0, 0);
            } else {
                int deleted = getContentResolver().delete(uri, null, null);
                if (deleted > 0) scanAudioLibrary();
                else android.widget.Toast.makeText(this, "امکان حذف این فایل وجود ندارد.", android.widget.Toast.LENGTH_LONG).show();
            }
        } catch (RecoverableSecurityException recoverable) {
            pendingDeleteUri = Uri.parse(uriText);
            try { startIntentSenderForResult(recoverable.getUserAction().getActionIntent().getIntentSender(), DELETE_PERMISSION_REQUEST, null, 0, 0, 0); }
            catch (Exception error) { android.widget.Toast.makeText(this, "درخواست اجازه حذف انجام نشد.", android.widget.Toast.LENGTH_LONG).show(); }
        } catch (Exception error) {
            android.util.Log.e("AYDIN", "Audio delete request failed", error);
            android.widget.Toast.makeText(this, "حذف آهنگ انجام نشد.", android.widget.Toast.LENGTH_LONG).show();
        }
    }
    private void runJs(String script) { if (webView != null && pageReady) webView.post(() -> webView.evaluateJavascript(script, null)); }
    private void registerAudioObserver() {
        if (audioObserver != null) return;
        audioObserver = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange, Uri uri) { handler.removeCallbacks(scanRunnable); handler.postDelayed(scanRunnable, 700); }
        };
        getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, audioObserver);
    }
    private final Runnable scanRunnable = this::scanAudioLibrary;
    private void sendCachedAudioLibrary() {
        if (webView == null || !pageReady) return;
        android.content.SharedPreferences prefs = getSharedPreferences("audio_library_cache", MODE_PRIVATE);
        String cached = prefs.getString("tracks", null);
        if (cached != null) {
            try {
                JSONArray tracks = new JSONArray(cached);
                nativeLibraryView.setTracks(tracks);
                audioTrackCount = tracks.length();
                if (nativeHomeView != null) nativeHomeView.setTrack(currentTitle, currentArtist, audioTrackCount);
                runJs("window.onAndroidAudioLibrary && window.onAndroidAudioLibrary(" + tracks + ");");
            } catch (Exception ignored) {}
        }
    }

    private void scanAudioLibrary() {
        if (!hasAudioPermission() || webView == null || !pageReady) return;
        // Deliver cached tracks immediately; never query MediaStore on the UI thread.
        sendCachedAudioLibrary();
        if (libraryScanInProgress) { libraryScanPending = true; return; }
        libraryScanInProgress = true;
        libraryExecutor.execute(() -> {
            JSONArray tracks = new JSONArray();
            Exception failure = null;
            String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION};
            try (Cursor cursor = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
                if (cursor != null) {
                    int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                    int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                    int artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                    int durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                    while (cursor.moveToNext()) {
                        Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idCol));
                        JSONObject item = new JSONObject();
                        item.put("uri", uri.toString());
                        item.put("title", cursor.getString(titleCol) == null ? "بدون عنوان" : cursor.getString(titleCol));
                        item.put("artist", cursor.getString(artistCol) == null ? "ناشناخته" : cursor.getString(artistCol));
                        item.put("duration", Math.max(0, cursor.getLong(durationCol) / 1000));
                        tracks.put(item);
                    }
                }
            } catch (Exception error) { failure = error; }
            final Exception scanError = failure;
            final JSONArray result = tracks;
            handler.post(() -> {
                libraryScanInProgress = false;
                if (scanError == null) {
                    getSharedPreferences("audio_library_cache", MODE_PRIVATE).edit()
                            .putString("tracks", result.toString()).apply();
                    nativeLibraryView.setTracks(result);
                    audioTrackCount = result.length();
                    if (nativeHomeView != null) nativeHomeView.setTrack(currentTitle, currentArtist, audioTrackCount);
                    runJs("window.onAndroidAudioLibrary && window.onAndroidAudioLibrary(" + result + ");");
                    runJs("window.onAndroidAudioPermission && window.onAndroidAudioPermission(true);");
                    registerAudioObserver();
                } else {
                    android.util.Log.w("AYDIN", "Audio library scan failed", scanError);
                    sendCachedAudioLibrary();
                }
                if (libraryScanPending) {
                    libraryScanPending = false;
                    handler.post(this::scanAudioLibrary);
                }
            });
        });
    }

    private void releaseNativePlayer() {
        handler.removeCallbacks(progressRunnable);
        if (nativePlayer != null) {
            try { nativePlayer.stop(); } catch (Exception ignored) {}
            try { nativePlayer.reset(); } catch (Exception ignored) {}
            try { nativePlayer.release(); } catch (Exception ignored) {}
            nativePlayer = null;
        }
        if (audioManager != null) {
            try {
                if (Build.VERSION.SDK_INT >= 26 && audioFocusRequest != null) audioManager.abandonAudioFocusRequest(audioFocusRequest);
                else audioManager.abandonAudioFocus(audioFocusListener);
            } catch (Exception ignored) {}
            audioFocusRequest = null;
        }
        if (spatializer != null) {
            try { spatializer.setEnabled(false); spatializer.release(); } catch (Exception ignored) {}
            spatializer = null;
        }
        if (equalizer != null) {
            try { equalizer.setEnabled(false); equalizer.release(); } catch (Exception ignored) {}
            equalizer = null;
        }
        if (visualizer != null) {
            try { visualizer.setEnabled(false); visualizer.release(); } catch (Exception ignored) {}
            visualizer = null;
        }
    }
    private void playNative(String uriText, String title, String artist) {
        currentTitle = title == null ? "AYDIN Music Player" : title;
        currentArtist = artist == null ? "در حال پخش" : artist;
        if (nativePlayerView != null) nativePlayerView.setTrack(currentTitle, currentArtist, 0);
        if (nativeHomeView != null) nativeHomeView.setTrack(currentTitle, currentArtist, audioTrackCount);
        releaseNativePlayer();
        try {
            if (audioManager != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    audioFocusRequest = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                            .setOnAudioFocusChangeListener(audioFocusListener).build();
                    audioManager.requestAudioFocus(audioFocusRequest);
                } else {
                    audioManager.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                }
            }
            nativePlayer = new MediaPlayer();
            nativePlayer.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            nativePlayer.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            nativePlayer.setVolume(playerVolume, playerVolume);
            nativePlayer.setDataSource(this, Uri.parse(uriText));
            nativePlayer.setOnPreparedListener(mp -> {
                try {
                    mp.setVolume(playerVolume, playerVolume);
                    mp.start();
                    if (nativePlayerView != null) { nativePlayerView.setTrack(currentTitle, currentArtist, mp.getDuration()); nativePlayerView.setPlaying(true); }
                    if (nativeHomeView != null) { nativeHomeView.setTrack(currentTitle, currentArtist, audioTrackCount); nativeHomeView.setPlaying(true); }
                    applySpatialEffect();
                    applyEqualizer();
                    startVisualizer();
                    updatePlaybackNotification(true);
                    runJs("window.onNativeAudioState && window.onNativeAudioState(true);");
                    handler.post(progressRunnable);
                } catch (Exception error) {
                    android.util.Log.e("AYDIN", "Audio start failed", error);
                    runJs("window.onNativeAudioError && window.onNativeAudioError();");
                    releaseNativePlayer();
                }
            });
            nativePlayer.setOnCompletionListener(mp -> {
                handler.removeCallbacks(progressRunnable);
                if (nativePlayerView != null) { nativePlayerView.setPlaying(false); nativePlayerView.setProgress(mp.getDuration(), mp.getDuration()); }
                if (nativeHomeView != null) nativeHomeView.setPlaying(false);
                runJs("window.onNativeAudioEnded && window.onNativeAudioEnded();");
            });
            nativePlayer.setOnErrorListener((mp, what, extra) -> {
                handler.removeCallbacks(progressRunnable);
                if (nativePlayerView != null) nativePlayerView.setPlaying(false);
                if (nativeHomeView != null) nativeHomeView.setPlaying(false);
                runJs("window.onNativeAudioError && window.onNativeAudioError();");
                return true;
            });
            nativePlayer.prepareAsync();
        } catch (Exception e) {
            releaseNativePlayer();
            runJs("window.onNativeAudioError && window.onNativeAudioError();");
        }
    }
    private final Runnable progressRunnable = new Runnable() {
        @Override public void run() {
            if (nativePlayer != null && nativePlayer.isPlaying()) {
                try {
                    runJs("window.onNativeAudioProgress && window.onNativeAudioProgress(" +
                            nativePlayer.getCurrentPosition() + "," + nativePlayer.getDuration() + ");");
                    if (nativePlayerView != null) nativePlayerView.setProgress(nativePlayer.getCurrentPosition(), nativePlayer.getDuration());
                    handler.postDelayed(this, 500);
                } catch (IllegalStateException ignored) {}
            }
        }
    };

    private String spatialMode = "speakers";
    private int spatialStrength = 1000;
    private int bassDb = 4, midDb = 1, trebleDb = 6;
    private void applySpatialEffect() {
        if (nativePlayer == null) return;
        try {
            if (spatializer != null) { spatializer.setEnabled(false); spatializer.release(); spatializer = null; }
            if (!"off".equals(spatialMode)) {
                spatializer = new Virtualizer(0, nativePlayer.getAudioSessionId());
                if (spatializer.getStrengthSupported()) spatializer.setStrength((short)Math.max(0, Math.min(1000, spatialStrength)));
                spatializer.setEnabled(true);
            }
        } catch (Exception error) { android.util.Log.w("AYDIN", "Spatial effect unavailable", error); spatializer = null; }
    }
    private void startVisualizer() {
        if (nativePlayer == null || !nativePlayer.isPlaying()) return;
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VISUALIZER_PERMISSION_REQUEST);
            return;
        }
        try {
            if (visualizer != null) { visualizer.setEnabled(false); visualizer.release(); }
            visualizer = new Visualizer(nativePlayer.getAudioSessionId());
            visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] waveform, int samplingRate) {}
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int samplingRate) {
                    int bins = 12;
                    int[] levels = new int[bins];
                    for (int i = 0; i < bins; i++) {
                        int start = 2 + i * Math.max(1, (fft.length - 2) / bins);
                        double sum = 0;
                        for (int j = start; j < Math.min(fft.length, start + Math.max(1, (fft.length - 2) / bins)); j += 2) {
                            int re = fft[j], im = j + 1 < fft.length ? fft[j + 1] : 0;
                            sum += Math.sqrt(re * re + im * im);
                        }
                        levels[i] = (int)Math.max(0, Math.min(100, sum / 5));
                    }
                    StringBuilder data = new StringBuilder("[");
                    for (int i = 0; i < levels.length; i++) { if (i > 0) data.append(','); data.append(levels[i]); }
                    data.append(']');
                    if (nativePlayerView != null) nativePlayerView.setSpectrum(levels);
                    runJs("window.onNativeAudioSpectrum && window.onNativeAudioSpectrum(" + data + ");");
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            visualizer.setEnabled(true);
        } catch (Exception error) {
            android.util.Log.w("AYDIN", "Visualizer unavailable", error);
            if (visualizer != null) { try { visualizer.release(); } catch (Exception ignored) {} visualizer = null; }
        }
    }
    private void applyEqualizer() {
        if (nativePlayer == null) return;
        try {
            if (equalizer != null) { equalizer.setEnabled(false); equalizer.release(); equalizer = null; }
            equalizer = new Equalizer(0, nativePlayer.getAudioSessionId());
            short bands = equalizer.getNumberOfBands();
            if (bands > 0) {
                short[] range = equalizer.getBandLevelRange();
                for (short band = 0; band < bands; band++) {
                    int center = equalizer.getCenterFreq(band) / 1000;
                    int db = center <= 250 ? bassDb : (center <= 2500 ? midDb : trebleDb);
                    equalizer.setBandLevel(band, (short)Math.max(range[0], Math.min(range[1], db * 100)));
                }
            }
            equalizer.setEnabled(true);
        } catch (Exception error) { android.util.Log.w("AYDIN", "Equalizer unavailable", error); equalizer = null; }
    }
    private void updatePlaybackNotification(boolean playing) {
        if (nativePlayer == null) return;
        try {
        Intent intent = new Intent(this, PlaybackNotificationService.class);
        intent.setAction(PlaybackNotificationService.ACTION_UPDATE);
        intent.putExtra(PlaybackNotificationService.EXTRA_TITLE, currentTitle);
        intent.putExtra(PlaybackNotificationService.EXTRA_ARTIST, currentArtist);
        intent.putExtra(PlaybackNotificationService.EXTRA_PLAYING, playing);
        try {
            intent.putExtra(PlaybackNotificationService.EXTRA_POSITION, nativePlayer.getCurrentPosition());
            intent.putExtra(PlaybackNotificationService.EXTRA_DURATION, nativePlayer.getDuration());
        } catch (IllegalStateException ignored) {
            intent.putExtra(PlaybackNotificationService.EXTRA_POSITION, 0);
            intent.putExtra(PlaybackNotificationService.EXTRA_DURATION, 0);
        }
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent); else startService(intent);
        } catch (RuntimeException error) {
            android.util.Log.e("AYDIN", "Could not start media notification", error);
        }
    }
    public class MediaBridge {
        @JavascriptInterface public void requestPermissionAndScan() {
            runOnUiThread(() -> {
                if (hasAudioPermission()) { registerAudioObserver(); scanAudioLibrary(); }
                else if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{audioPermission()}, AUDIO_PERMISSION_REQUEST);
            });
        }
        @JavascriptInterface public void openNativePlayer() { runOnUiThread(() -> showNativePlayer()); }
        @JavascriptInterface public void play(String uri, String title, String artist) { runOnUiThread(() -> playNative(uri, title, artist)); }
        @JavascriptInterface public void stop() { runOnUiThread(() -> { releaseNativePlayer(); stopService(new Intent(MainActivity.this, PlaybackNotificationService.class)); }); }
        @JavascriptInterface public void pause() { runOnUiThread(() -> {
            if (nativePlayer != null && nativePlayer.isPlaying()) nativePlayer.pause();
            updatePlaybackNotification(false);
            if (nativePlayerView != null) nativePlayerView.setPlaying(false);
            if (nativeHomeView != null) nativeHomeView.setPlaying(false);
            handler.removeCallbacks(progressRunnable);
        }); }
        @JavascriptInterface public void resume() { runOnUiThread(() -> {
            if (nativePlayer != null) try { nativePlayer.start(); startVisualizer(); updatePlaybackNotification(true); if (nativePlayerView != null) nativePlayerView.setPlaying(true); if (nativeHomeView != null) nativeHomeView.setPlaying(true); handler.post(progressRunnable); } catch (IllegalStateException ignored) {}
        }); }
        @JavascriptInterface public void seekTo(int ms) { runOnUiThread(() -> {
            if (nativePlayer != null) try { nativePlayer.seekTo(Math.max(0, ms)); } catch (IllegalStateException ignored) {}
        }); }
        @JavascriptInterface public void setSpatialEffect(String mode, int strength) {
            runOnUiThread(() -> {
                spatialMode = mode == null ? "off" : mode;
                spatialStrength = Math.max(0, Math.min(1000, strength));
                applySpatialEffect();
            });
        }
        @JavascriptInterface public void setEqualizer(int bass, int mid, int treble) {
            runOnUiThread(() -> {
                bassDb = Math.max(-10, Math.min(12, bass));
                midDb = Math.max(-10, Math.min(12, mid));
                trebleDb = Math.max(-10, Math.min(12, treble));
                applyEqualizer();
            });
        }
        @JavascriptInterface public void setFavorite(String uri, boolean favorite) { runOnUiThread(() -> { if (nativeLibraryView != null) nativeLibraryView.setFavorite(uri, favorite); }); }
        @JavascriptInterface public void setVolume(float value) {
            playerVolume = Math.max(0f, Math.min(1f, value));
            runOnUiThread(() -> { if (nativePlayer != null) nativePlayer.setVolume(playerVolume, playerVolume); });
        }
    }
    public class ShareBridge {
        @JavascriptInterface public void shareText(String text) {
            runOnUiThread(() -> {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                startActivity(Intent.createChooser(send, "اشتراک‌گذاری"));
            });
        }
        @JavascriptInterface public void shareTrack(String uriText, String title, String artist) {
            runOnUiThread(() -> {
                try {
                    Uri uri = Uri.parse(uriText);
                    String mime = getContentResolver().getType(uri);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType(mime == null ? "audio/*" : mime);
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra(Intent.EXTRA_SUBJECT, title == null ? "آهنگ" : title);
                    send.putExtra(Intent.EXTRA_TEXT, (title == null ? "" : title) + " - " + (artist == null ? "" : artist));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "اشتراک‌گذاری آهنگ"));
                } catch (Exception e) { shareText((title == null ? "" : title) + " - " + (artist == null ? "" : artist)); }
            });
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == DELETE_PERMISSION_REQUEST) {
            if (resultCode == RESULT_OK && pendingDeleteUri != null && Build.VERSION.SDK_INT == 29) {
                try { getContentResolver().delete(pendingDeleteUri, null, null); } catch (Exception ignored) {}
            }
            pendingDeleteUri = null;
            if (resultCode == RESULT_OK) scanAudioLibrary();
            return;
        }
        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    results = new Uri[count];
                    for (int i = 0; i < count; i++) {
                        Uri uri = data.getClipData().getItemAt(i).getUri();
                        results[i] = uri; persistReadPermission(uri, data.getFlags());
                    }
                } else if (data.getData() != null) {
                    Uri uri = data.getData(); results = new Uri[]{uri}; persistReadPermission(uri, data.getFlags());
                }
            }
            filePathCallback.onReceiveValue(results); filePathCallback = null;
            handler.postDelayed(this::showNativeHome, 900);
        }
    }
    private void persistReadPermission(Uri uri, int flags) {
        if ((flags & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0 && (flags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (SecurityException ignored) {}
        }
    }
    @Override protected void onDestroy() {
        releaseNativePlayer();
        libraryExecutor.shutdownNow();
        if (audioObserver != null) getContentResolver().unregisterContentObserver(audioObserver);
        try { unregisterReceiver(mediaControlReceiver); } catch (Exception ignored) {}
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (nativeHomeView != null && nativeHomeView.getVisibility() == View.VISIBLE) { super.onBackPressed(); return; }
        if (nativeSettingsView != null && nativeSettingsView.getVisibility() == View.VISIBLE) { showNativePlayer(); return; }
        if (nativeLibraryView != null && nativeLibraryView.getVisibility() == View.VISIBLE) { showNativePlayer(); return; }
        if (nativePlayerView != null && nativePlayerView.getVisibility() == View.VISIBLE) { hideNativePlayer(); return; }
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }
}