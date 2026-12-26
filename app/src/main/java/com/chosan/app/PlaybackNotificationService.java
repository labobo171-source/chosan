package com.chosan.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.media.session.MediaButtonReceiver;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

public class PlaybackNotificationService extends Service {
    public static final String ACTION_UPDATE = "com.chosan.app.UPDATE_PLAYBACK";
    public static final String ACTION_CONTROL = "com.chosan.app.MEDIA_CONTROL";
    public static final String EXTRA_TITLE = "title", EXTRA_ARTIST = "artist", EXTRA_PLAYING = "playing";
    public static final String EXTRA_POSITION = "position", EXTRA_DURATION = "duration";
    public static final String EXTRA_SEEK_POSITION = "seek_position";
    private static final String CHANNEL = "aydin_playback";
    private static final int NOTIFICATION_ID = 7101;
    private MediaSessionCompat session;
    private String title = "AYDIN Music Player", artist = "در حال پخش";
    private boolean playing;
    private long positionMs, durationMs;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        session = new MediaSessionCompat(this, "AYDINMusic");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { sendControl("play"); }
            @Override public void onPause() { sendControl("pause"); }
            @Override public void onSkipToNext() { sendControl("next"); }
            @Override public void onSkipToPrevious() { sendControl("previous"); }
            @Override public void onSeekTo(long position) { sendControl("seek", position); }
        });
        session.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setActive(true);
    }
    private void sendControl(String command) { sendControl(command, -1); }
    private void sendControl(String command, long position) {
        Intent i = new Intent(ACTION_CONTROL); i.setPackage(getPackageName()); i.putExtra("command", command);
        if (position >= 0) i.putExtra(EXTRA_SEEK_POSITION, position);
        sendBroadcast(i);
    }
    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CHANNEL, "پخش موسیقی", NotificationManager.IMPORTANCE_LOW);
            c.setDescription("کنترل پخش موسیقی AYDIN"); c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            title = intent.getStringExtra(EXTRA_TITLE) == null ? title : intent.getStringExtra(EXTRA_TITLE);
            artist = intent.getStringExtra(EXTRA_ARTIST) == null ? artist : intent.getStringExtra(EXTRA_ARTIST);
            playing = intent.getBooleanExtra(EXTRA_PLAYING, playing);
            positionMs = Math.max(0, intent.getLongExtra(EXTRA_POSITION, positionMs));
            durationMs = Math.max(0, intent.getLongExtra(EXTRA_DURATION, durationMs));
        }
        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE |
                PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_SKIP_TO_NEXT |
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SEEK_TO;
        session.setMetadata(new MediaMetadataCompat.Builder().putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist).putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs).build());
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions).setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, positionMs, playing ? 1f : 0f).build());
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title).setContentText(artist)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(playing)
                .addAction(new NotificationCompat.Action(android.R.drawable.ic_media_previous, "قبلی", controlPending("previous", 1)))
                .addAction(new NotificationCompat.Action(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "مکث" : "پخش", controlPending(playing ? "pause" : "play", 2)))
                .addAction(new NotificationCompat.Action(android.R.drawable.ic_media_next, "بعدی", controlPending("next", 3)))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2))
                .build();
        startForeground(NOTIFICATION_ID, n);
        return START_STICKY;
    }
    private PendingIntent controlPending(String command, int request) {
        Intent i = new Intent(ACTION_CONTROL); i.setPackage(getPackageName()); i.putExtra("command", command);
        return PendingIntent.getBroadcast(this, request, i, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }
    @Override public void onDestroy() { if (session != null) { session.setActive(false); session.release(); } super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
