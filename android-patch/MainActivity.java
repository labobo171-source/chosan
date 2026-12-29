package com.aydin.webview;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadata;
import android.graphics.BitmapFactory;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.media.MediaPlayer;
import android.media.AudioAttributes;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int AUDIO_PERMISSION_REQUEST = 1002;
    private static final int DELETE_AUDIO_REQUEST = 1003;
    private MediaPlayer nativePlayer;
    private MediaSession mediaSession;
    private NotificationManager notificationManager;
    private static final String CHANNEL_ID = "aydin_playback";
    private static final String ACTION_PLAY = "com.aydin.webview.PLAY";
    private static final String ACTION_PAUSE = "com.aydin.webview.PAUSE";
    private static final String ACTION_PREVIOUS = "com.aydin.webview.PREVIOUS";
    private static final String ACTION_NEXT = "com.aydin.webview.NEXT";
    private String currentTitle = "AYDIN Music Player";
    private String currentArtist = "";
    private boolean mediaReceiverRegistered = false;
    private final BroadcastReceiver mediaActionReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (ACTION_PLAY.equals(action)) resumeFromMediaControls();
            else if (ACTION_PAUSE.equals(action)) pauseFromMediaControls();
            else if (ACTION_NEXT.equals(action)) sendMediaCommand("nextBtn");
            else if (ACTION_PREVIOUS.equals(action)) sendMediaCommand("prevBtn");
        }
    };
    private Equalizer nativeEq;
    private Virtualizer nativeVirtualizer;
    private BassBoost nativeBassBoost;
    private LoudnessEnhancer nativeAmplifier;
    private Visualizer nativeVisualizer;
    private boolean fxSpeakers = true, fxSurround = false, fxTreble = true;
    private int bassDb = 3, midDb = 1, trebleDb = 4, volumePercent = 80;
    private final Handler audioHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressTicker = new Runnable() {
        @Override public void run() {
            if (nativePlayer != null) {
                try {
                    if (nativePlayer.isPlaying()) {
                        long pos = nativePlayer.getCurrentPosition();
                        long dur = nativePlayer.getDuration();
                        if (webView != null) webView.evaluateJavascript("window.onNativeAudioProgress && window.onNativeAudioProgress(" + pos + "," + dur + ")", null);
                    }
                } catch (Exception ignored) {}
                audioHandler.postDelayed(this, 500);
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xff050817);
        getWindow().setNavigationBarColor(0xff050817);
        setupMediaSession();
        setupPlaybackNotification();
        webView = new WebView(this);
        webView.setBackgroundColor(0xff050817);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setDefaultTextEncodingName("UTF-8");
        webView.addJavascriptInterface(new MusicBridge(), "AydinAndroid");
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return false; }
            @Override public void onPageFinished(WebView view, String url) { requestAudioPermissionIfNeeded(); }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try { startActivityForResult(params.createIntent(), FILE_CHOOSER_REQUEST); }
                catch (Exception e) { fileCallback = null; callback.onReceiveValue(null); return false; }
                return true;
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private String audioPermission() {
        if (Build.VERSION.SDK_INT >= 33) return "android.permission.READ_MEDIA_AUDIO";
        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }
    private boolean hasAudioPermission() { return checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED; }
    private boolean hasVisualizerPermission() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    private void requestAudioPermissionIfNeeded() {
        if (!hasAudioPermission() || !hasVisualizerPermission()) requestPermissions(new String[]{audioPermission(), Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION_REQUEST);
        else sendLibraryToPage();
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (hasAudioPermission()) {
                sendLibraryToPage();
                if (nativePlayer != null && nativePlayer.isPlaying() && hasVisualizerPermission()) startNativeVisualizer();
            } else if (webView != null) webView.evaluateJavascript("window.onAndroidLibraryDenied && window.onAndroidLibraryDenied()", null);
        }
    }
    private JSONArray queryAudio() {
        JSONArray list = new JSONArray();
        if (!hasAudioPermission()) return list;
        Uri collection = Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED};
        String selection = MediaStore.Audio.Media.IS_MUSIC + "!=0";
        try (Cursor c = getContentResolver().query(collection, projection, selection, null, MediaStore.Audio.Media.DATE_ADDED + " DESC, " + MediaStore.Audio.Media._ID + " DESC")) {
            if (c != null) while (c.moveToNext()) {
                long id = c.getLong(0);
                Uri uri = ContentUris.withAppendedId(collection, id);
                JSONObject item = new JSONObject();
                item.put("id", id); item.put("title", c.getString(1) == null ? "Unknown" : c.getString(1));
                item.put("artist", c.getString(2) == null ? "Unknown artist" : c.getString(2));
                item.put("duration", c.getLong(3) / 1000.0); item.put("dateAdded", c.getLong(4)); item.put("url", uri.toString());
                list.put(item);
            }
        } catch (Exception ignored) {}
        return list;
    }
    private void sendLibraryToPage() {
        if (webView == null) return;
        String json = queryAudio().toString();
        webView.evaluateJavascript("window.loadAndroidLibrary && window.loadAndroidLibrary(" + JSONObject.quote(json) + ")", null);
    }
    private class MusicBridge {
        @JavascriptInterface public String getAudioLibrary() { return queryAudio().toString(); }
        @JavascriptInterface public void refreshAudioLibrary() { runOnUiThread(() -> sendLibraryToPage()); }
        @JavascriptInterface public boolean hasPermission() { return hasAudioPermission(); }
        @JavascriptInterface public void requestPermission() { runOnUiThread(() -> requestAudioPermissionIfNeeded()); }
        @JavascriptInterface public void playAudio(String uriText) { runOnUiThread(() -> startNativeAudio(uriText)); }
        @JavascriptInterface public void setTrackMetadata(String title, String artist) {
            runOnUiThread(() -> { currentTitle = title == null ? "AYDIN Music Player" : title; currentArtist = artist == null ? "" : artist; updateMediaMetadata(); });
        }
        @JavascriptInterface public void pauseAudio() { runOnUiThread(() -> { if (nativePlayer != null) try { nativePlayer.pause(); updateMediaPlaybackState(false); if (webView != null) webView.evaluateJavascript("window.onNativeAudioPaused && window.onNativeAudioPaused()", null); } catch (Exception ignored) {} }); }
        @JavascriptInterface public void resumeAudio() { runOnUiThread(() -> {
            if (nativePlayer != null) try {
                if (!nativePlayer.isPlaying()) nativePlayer.start();
                updateMediaPlaybackState(true);
                audioHandler.removeCallbacks(progressTicker);
                audioHandler.post(progressTicker);
                if (webView != null) webView.evaluateJavascript("window.onNativeAudioResumed && window.onNativeAudioResumed()", null);
                if (nativeVisualizer == null && hasVisualizerPermission()) startNativeVisualizer();
            } catch (Exception e) { notifyAudioError(e); }
        }); }
        @JavascriptInterface public void togglePlayback() { runOnUiThread(() -> {
            if (nativePlayer == null) return;
            try {
                if (nativePlayer.isPlaying()) {
                    nativePlayer.pause();
                    updateMediaPlaybackState(false);
                    if (webView != null) webView.evaluateJavascript("window.onNativeAudioPaused && window.onNativeAudioPaused()", null);
                } else {
                    nativePlayer.start();
                    updateMediaPlaybackState(true);
                    audioHandler.removeCallbacks(progressTicker);
                    audioHandler.post(progressTicker);
                    if (webView != null) webView.evaluateJavascript("window.onNativeAudioResumed && window.onNativeAudioResumed()", null);
                    if (nativeVisualizer == null && hasVisualizerPermission()) startNativeVisualizer();
                }
            } catch (Exception e) { notifyAudioError(e); }
        }); }
        @JavascriptInterface public void seekAudio(int positionMs) { runOnUiThread(() -> { if (nativePlayer != null) try { nativePlayer.seekTo(Math.max(0, positionMs)); } catch (Exception ignored) {} }); }
        @JavascriptInterface public void releaseAudio() { runOnUiThread(() -> releaseNativeAudio()); }
        @JavascriptInterface public void shareAudio(String uriText, String title) {
            runOnUiThread(() -> {
                try {
                    Uri audioUri = Uri.parse(uriText);
                    Intent shareIntent = new Intent(Intent.ACTION_SEND);
                    shareIntent.setType("audio/*");
                    shareIntent.putExtra(Intent.EXTRA_STREAM, audioUri);
                    shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
                    shareIntent.putExtra(Intent.EXTRA_TEXT, title);
                    shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(shareIntent, "اشتراک‌گذاری آهنگ"));
                } catch (Exception e) { Log.e("AYDIN_SHARE", "Audio share failed", e); }
            });
        }
        @JavascriptInterface public void deleteAudio(String uriText) {
            runOnUiThread(() -> {
                try {
                    Uri audioUri = Uri.parse(uriText);
                    if (Build.VERSION.SDK_INT >= 30) {
                        PendingIntent request = MediaStore.createDeleteRequest(
                            getContentResolver(), java.util.Collections.singletonList(audioUri));
                        startIntentSenderForResult(request.getIntentSender(), DELETE_AUDIO_REQUEST,
                            null, 0, 0, 0);
                    } else {
                        try {
                            getContentResolver().delete(audioUri, null, null);
                            sendLibraryToPage();
                        } catch (RecoverableSecurityException recoverable) {
                            startIntentSenderForResult(
                                recoverable.getUserAction().getActionIntent().getIntentSender(),
                                DELETE_AUDIO_REQUEST, null, 0, 0, 0);
                        }
                    }
                } catch (Exception e) { Log.e("AYDIN_DELETE", "Audio delete request failed", e); }
            });
        }
        @JavascriptInterface public void setEffect(String name, boolean enabled) { runOnUiThread(() -> {
            if ("speakers".equals(name)) fxSpeakers = enabled;
            else if ("surround".equals(name)) fxSurround = enabled;
            else if ("treble".equals(name)) fxTreble = enabled;
            applyAudioEffects();
        }); }
        @JavascriptInterface public void setEq(String band, int value) { runOnUiThread(() -> {
            if ("bass".equals(band)) bassDb = value;
            else if ("mid".equals(band)) midDb = value;
            else if ("treble".equals(band)) trebleDb = value;
            applyAudioEffects();
        }); }
        @JavascriptInterface public void setVolume(int value) { runOnUiThread(() -> {
            volumePercent = Math.max(0, Math.min(100, value));
            applyAudioEffects();
        }); }
    }

    private void startNativeAudio(String uriText) {
        releaseNativeAudio();
        try {
            Uri audioUri = Uri.parse(uriText);
            nativePlayer = new MediaPlayer();
            nativePlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            nativePlayer.setOnPreparedListener(mp -> {
                try {
                    mp.start();
                    updateMediaMetadata();
                    updateMediaPlaybackState(true);
                    applyAudioEffects();
                    startNativeVisualizer();
                    if (webView != null) webView.evaluateJavascript("window.onNativeAudioPrepared && window.onNativeAudioPrepared(" + mp.getDuration() + ")", null);
                    audioHandler.removeCallbacks(progressTicker);
                    audioHandler.post(progressTicker);
                } catch (Exception e) { notifyAudioError(e); }
            });
            nativePlayer.setOnCompletionListener(mp -> {
                if (webView != null) webView.evaluateJavascript("window.onNativeAudioCompleted && window.onNativeAudioCompleted()", null);
            });
            nativePlayer.setOnErrorListener((mp, what, extra) -> {
                notifyAudioError(new Exception("MediaPlayer error " + what + "/" + extra));
                return true;
            });
            try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(audioUri, "r")) {
                if (pfd == null) throw new java.io.IOException("Audio file unavailable: " + audioUri);
                nativePlayer.setDataSource(pfd.getFileDescriptor());
            } catch (Exception descriptorError) {
                Log.w("AYDIN_AUDIO", "File descriptor open failed for " + audioUri, descriptorError);
                nativePlayer.reset();
                nativePlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                nativePlayer.setOnPreparedListener(mp -> {
                    try {
                        mp.start();
                        updateMediaMetadata();
                        updateMediaPlaybackState(true);
                        applyAudioEffects();
                        startNativeVisualizer();
                        if (webView != null) webView.evaluateJavascript("window.onNativeAudioPrepared && window.onNativeAudioPrepared(" + mp.getDuration() + ")", null);
                        audioHandler.removeCallbacks(progressTicker);
                        audioHandler.post(progressTicker);
                    } catch (Exception e) { notifyAudioError(e); }
                });
                nativePlayer.setOnCompletionListener(mp -> {
                    if (webView != null) webView.evaluateJavascript("window.onNativeAudioCompleted && window.onNativeAudioCompleted()", null);
                });
                nativePlayer.setOnErrorListener((mp, what, extra) -> {
                    notifyAudioError(new Exception("MediaPlayer error " + what + "/" + extra + " URI=" + audioUri));
                    return true;
                });
                nativePlayer.setDataSource(this, audioUri);
            }
            nativePlayer.prepareAsync();
        } catch (Exception e) { notifyAudioError(e); }
    }

    private void setupMediaSession() {
        mediaSession = new MediaSession(this, "AYDIN");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resumeFromMediaControls(); }
            @Override public void onPause() { pauseFromMediaControls(); }
            @Override public void onSkipToNext() { sendMediaCommand("nextBtn"); }
            @Override public void onSkipToPrevious() { sendMediaCommand("prevBtn"); }
            @Override public void onSeekTo(long position) {
                if (nativePlayer != null) try { nativePlayer.seekTo((int) Math.max(0, position)); } catch (Exception ignored) {}
            }
        });
        mediaSession.setActive(true);
        updateMediaMetadata();
        updateMediaPlaybackState(false);
    }
    private void setupPlaybackNotification() {
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "پخش موسیقی", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("کنترل پخش موسیقی AYDIN");
            notificationManager.createNotificationChannel(channel);
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_PLAY); filter.addAction(ACTION_PAUSE);
        filter.addAction(ACTION_PREVIOUS); filter.addAction(ACTION_NEXT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mediaActionReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(mediaActionReceiver, filter);
        mediaReceiverRegistered = true;
    }
    private PendingIntent mediaAction(String action, int requestCode) {
        Intent intent = new Intent(action).setPackage(getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(this, requestCode, intent, flags);
    }
    private void updateMediaMetadata() {
        if (mediaSession == null) return;
        MediaMetadata metadata = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentArtist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "AYDIN")
            .build();
        mediaSession.setMetadata(metadata);
    }
    private void updateMediaPlaybackState(boolean playing) {
        if (mediaSession == null) return;
        long position = 0;
        long duration = 0;
        try { if (nativePlayer != null) { position = nativePlayer.getCurrentPosition(); duration = nativePlayer.getDuration(); } } catch (Exception ignored) {}
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE |
            PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
        PlaybackState state = new PlaybackState.Builder()
            .setActions(actions)
            .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position, playing ? 1f : 0f)
            .build();
        mediaSession.setPlaybackState(state);
        mediaSession.setActive(true);
        showPlaybackNotification(playing);
    }
    private void showPlaybackNotification(boolean playing) {
        if (notificationManager == null || mediaSession == null) return;
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 10, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentTitle).setContentText(currentArtist)
            .setContentIntent(contentIntent).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing).setShowWhen(false)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "قبلی", mediaAction(ACTION_PREVIOUS, 11)).build())
            .addAction(new Notification.Action.Builder(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "مکث" : "پخش", mediaAction(playing ? ACTION_PAUSE : ACTION_PLAY, 12)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "بعدی", mediaAction(ACTION_NEXT, 13)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(mediaSession.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        notificationManager.notify(1001, builder.build());
    }
    private void resumeFromMediaControls() {
        if (nativePlayer == null) return;
        try {
            if (!nativePlayer.isPlaying()) nativePlayer.start();
            audioHandler.removeCallbacks(progressTicker); audioHandler.post(progressTicker);
            if (nativeVisualizer == null && hasVisualizerPermission()) startNativeVisualizer();
            updateMediaPlaybackState(true);
            if (webView != null) webView.evaluateJavascript("window.onNativeAudioResumed && window.onNativeAudioResumed()", null);
        } catch (Exception e) { notifyAudioError(e); }
    }
    private void pauseFromMediaControls() {
        if (nativePlayer == null) return;
        try {
            if (nativePlayer.isPlaying()) nativePlayer.pause();
            updateMediaPlaybackState(false);
            if (webView != null) webView.evaluateJavascript("window.onNativeAudioPaused && window.onNativeAudioPaused()", null);
        } catch (Exception e) { Log.w("AYDIN_AUDIO", "Pause from media controls failed", e); }
    }
    private void sendMediaCommand(String elementId) {
        if (webView != null) webView.post(() -> webView.evaluateJavascript(
            "document.getElementById('" + elementId + "') && document.getElementById('" + elementId + "').click()", null));
    }

    private void applyAudioEffects() {
        if (nativePlayer == null) return;
        try {
            int session = nativePlayer.getAudioSessionId();
            if (nativeEq == null) nativeEq = new Equalizer(0, session);
            if (nativeBassBoost == null) nativeBassBoost = new BassBoost(0, session);
            if (nativeVirtualizer == null) nativeVirtualizer = new Virtualizer(0, session);

            // Keep a little EQ headroom so combined effects do not clip loud masters.
            nativeEq.setEnabled(true);
            short bands = nativeEq.getNumberOfBands();
            short[] range = nativeEq.getBandLevelRange();
            for (short i = 0; i < bands; i++) {
                int[] freq = nativeEq.getBandFreqRange(i);
                int hz = (freq[0] + freq[1]) / 2;
                int requestedDb = hz < 250 ? Math.min(3, bassDb)
                    : hz < 2500 ? midDb : (fxTreble ? Math.min(4, trebleDb) : 0);
                int level = Math.max(range[0], Math.min(range[1], requestedDb * 100));
                nativeEq.setBandLevel(i, (short) level);
            }

            // Strong but deliberately below the hardware maximum to reduce harshness.
            nativeBassBoost.setStrength((short) (fxSpeakers ? 650 : 0));
            nativeBassBoost.setEnabled(fxSpeakers);
            int virtualizerStrength = fxSurround ? 850 : (fxSpeakers ? 650 : 0);
            if (fxSurround && fxSpeakers) virtualizerStrength = 950;
            nativeVirtualizer.setStrength((short) virtualizerStrength);
            nativeVirtualizer.setEnabled(fxSpeakers || fxSurround);

            // Software amplifier linked to the two 3D effects.
            // LoudnessEnhancer gain is expressed in millibels (400 = +4 dB).
            try {
                if (nativeAmplifier == null) nativeAmplifier = new LoudnessEnhancer(session);
                boolean spatialEffectsEnabled = fxSpeakers || fxSurround;
                nativeAmplifier.setTargetGain(spatialEffectsEnabled ? 400 : 0);
                nativeAmplifier.setEnabled(spatialEffectsEnabled);
            } catch (Exception amplifierError) {
                Log.w("AYDIN_AUDIO", "Software amplifier unavailable; continuing without it", amplifierError);
                if (nativeAmplifier != null) {
                    try { nativeAmplifier.setEnabled(false); nativeAmplifier.release(); } catch (Exception ignored) {}
                    nativeAmplifier = null;
                }
            }

            // Do not lower the user's playback volume when effects are enabled.
            // Keep the player output at the requested volume; effect processors
            // remain responsible for their own signal shaping.
            float output = volumePercent / 100f;
            nativePlayer.setVolume(output, output);
        } catch (Exception e) { Log.w("AYDIN_AUDIO", "Audio effect setup failed", e); }
    }
    private void startNativeVisualizer() {
        if (nativePlayer == null) return;
        if (!hasVisualizerPermission()) {
            if (webView != null) webView.evaluateJavascript("window.onNativeVisualizerStatus && window.onNativeVisualizerStatus(false,'مجوز تحلیل صدا داده نشده است')", null);
            return;
        }
        try {
            if (nativeVisualizer != null) {
                try { nativeVisualizer.setEnabled(false); nativeVisualizer.release(); } catch (Exception ignored) {}
                nativeVisualizer = null;
            }
            final int sessionId = nativePlayer.getAudioSessionId();
            nativeVisualizer = new Visualizer(sessionId);
            int[] captureRange = Visualizer.getCaptureSizeRange();
            nativeVisualizer.setCaptureSize(captureRange[1]);
            nativeVisualizer.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            nativeVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] waveform, int rate) {}
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int rate) {
                    if (webView == null || fft == null || fft.length < 8) return;
                    JSONArray bins = new JSONArray();
                    int usable = Math.min(48, (fft.length - 2) / 2);
                    for (int n = 0; n < usable; n++) {
                        int i = 2 + n * 2;
                        double real = fft[i];
                        double imaginary = fft[i + 1];
                        int magnitude = (int) Math.min(128, Math.round(Math.hypot(real, imaginary)));
                        bins.put(magnitude);
                    }
                    webView.post(() -> webView.evaluateJavascript(
                        "window.onNativeAudioSpectrum && window.onNativeAudioSpectrum(" + bins.toString() + ")", null));
                }
            }, Math.max(1, Visualizer.getMaxCaptureRate() / 2), false, true);
            int enabled = nativeVisualizer.setEnabled(true);
            if (enabled != Visualizer.SUCCESS) throw new IllegalStateException("Visualizer enable status=" + enabled);
            if (webView != null) webView.evaluateJavascript("window.onNativeVisualizerStatus && window.onNativeVisualizerStatus(true,'طیف صوتی فعال شد')", null);
        } catch (Exception e) {
            Log.w("AYDIN_AUDIO", "Visualizer unavailable", e);
            if (nativeVisualizer != null) { try { nativeVisualizer.release(); } catch (Exception ignored) {} nativeVisualizer = null; }
            if (webView != null) webView.evaluateJavascript("window.onNativeVisualizerStatus && window.onNativeVisualizerStatus(false," + JSONObject.quote(e.getMessage() == null ? "Visualizer unavailable" : e.getMessage()) + ")", null);
        }
    }

    private void notifyAudioError(Exception error) {
        String message = error == null ? "Playback failed" : error.getClass().getSimpleName() + ": " + error.getMessage();
        Log.e("AYDIN_AUDIO", "Native playback failed", error);
        if (webView != null) webView.evaluateJavascript("window.onNativeAudioError && window.onNativeAudioError(" + JSONObject.quote(message == null ? "Playback failed" : message) + ")", null);
        releaseNativeAudio();
    }
    private void releaseNativeAudio() {
        audioHandler.removeCallbacks(progressTicker);
        if (notificationManager != null) notificationManager.cancel(1001);
        if (nativeVisualizer != null) { try { nativeVisualizer.setEnabled(false); nativeVisualizer.release(); } catch (Exception ignored) {} nativeVisualizer = null; }
        if (nativeEq != null) { try { nativeEq.release(); } catch (Exception ignored) {} nativeEq = null; }
        if (nativeVirtualizer != null) { try { nativeVirtualizer.release(); } catch (Exception ignored) {} nativeVirtualizer = null; }
        if (nativeBassBoost != null) { try { nativeBassBoost.release(); } catch (Exception ignored) {} nativeBassBoost = null; }
        if (nativeAmplifier != null) { try { nativeAmplifier.setEnabled(false); nativeAmplifier.release(); } catch (Exception ignored) {} nativeAmplifier = null; }
        if (nativePlayer != null) {
            try { nativePlayer.reset(); } catch (Exception ignored) {}
            try { nativePlayer.release(); } catch (Exception ignored) {}
            nativePlayer = null;
        }
    }
    @Override protected void onResume() { super.onResume(); if (webView != null && hasAudioPermission()) sendLibraryToPage(); }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST && fileCallback != null) {
            Uri[] result = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            fileCallback.onReceiveValue(result); fileCallback = null;
        }
        if (requestCode == DELETE_AUDIO_REQUEST && resultCode == RESULT_OK) {
            sendLibraryToPage();
        }
    }
    @Override public void onBackPressed() { if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() {
        if (fileCallback != null) { fileCallback.onReceiveValue(null); fileCallback = null; }
        releaseNativeAudio();
        if (mediaReceiverRegistered) { try { unregisterReceiver(mediaActionReceiver); } catch (Exception ignored) {} mediaReceiverRegistered = false; }
        if (mediaSession != null) { mediaSession.setActive(false); mediaSession.release(); mediaSession = null; }
        if (notificationManager != null) notificationManager.cancel(1001);
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }
}
