package com.aydin.webview;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.media.MediaPlayer;
import android.media.AudioAttributes;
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
    private MediaPlayer nativePlayer;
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
    private void requestAudioPermissionIfNeeded() {
        if (!hasAudioPermission()) requestPermissions(new String[]{audioPermission()}, AUDIO_PERMISSION_REQUEST);
        else sendLibraryToPage();
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) sendLibraryToPage();
            else if (webView != null) webView.evaluateJavascript("window.onAndroidLibraryDenied && window.onAndroidLibraryDenied()", null);
        }
    }
    private JSONArray queryAudio() {
        JSONArray list = new JSONArray();
        if (!hasAudioPermission()) return list;
        Uri collection = Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION};
        String selection = MediaStore.Audio.Media.IS_MUSIC + "!=0";
        try (Cursor c = getContentResolver().query(collection, projection, selection, null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")) {
            if (c != null) while (c.moveToNext()) {
                long id = c.getLong(0);
                Uri uri = ContentUris.withAppendedId(collection, id);
                JSONObject item = new JSONObject();
                item.put("id", id); item.put("title", c.getString(1) == null ? "Unknown" : c.getString(1));
                item.put("artist", c.getString(2) == null ? "Unknown artist" : c.getString(2));
                item.put("duration", c.getLong(3) / 1000.0); item.put("url", uri.toString());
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
        @JavascriptInterface public void pauseAudio() { runOnUiThread(() -> { if (nativePlayer != null) try { nativePlayer.pause(); if (webView != null) webView.evaluateJavascript("window.onNativeAudioPaused && window.onNativeAudioPaused()", null); } catch (Exception ignored) {} }); }
        @JavascriptInterface public void seekAudio(int positionMs) { runOnUiThread(() -> { if (nativePlayer != null) try { nativePlayer.seekTo(Math.max(0, positionMs)); } catch (Exception ignored) {} }); }
        @JavascriptInterface public void releaseAudio() { runOnUiThread(() -> releaseNativeAudio()); }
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
    private void notifyAudioError(Exception error) {
        String message = error == null ? "Playback failed" : error.getClass().getSimpleName() + ": " + error.getMessage();
        Log.e("AYDIN_AUDIO", "Native playback failed", error);
        if (webView != null) webView.evaluateJavascript("window.onNativeAudioError && window.onNativeAudioError(" + JSONObject.quote(message == null ? "Playback failed" : message) + ")", null);
        releaseNativeAudio();
    }
    private void releaseNativeAudio() {
        audioHandler.removeCallbacks(progressTicker);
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
    }
    @Override public void onBackPressed() { if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() {
        if (fileCallback != null) { fileCallback.onReceiveValue(null); fileCallback = null; }
        releaseNativeAudio();
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }
}
