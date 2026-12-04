package io.github.r08remote;

// Screen-off media-session claim approach adapted from Anezium/R08-Access-Bridge
// MediaKeyGuard.java (Apache-2.0). See bundled license and NOTICE.
// Only verified ring keys reach the action router; Android owns media-session priority.

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioTrack;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.List;
import java.util.function.Predicate;

final class MediaKeyGuard {
    private final Context context;
    private final Handler handler;
    private final Predicate<KeyEvent> onKey;
    private final AudioManager audio;
    private MediaSession session;
    private AudioTrack silence;
    private boolean wanted;
    private boolean watching;
    private long lastClaim;
    private final Runnable releaseClip = this::releaseSilence;
    private boolean forwarding;
    private final Runnable resumeAfterForwarding = () -> {
        forwarding = false;
        claim();
    };
    private final Runnable reclaim = () -> {
        if (wanted && SystemClock.uptimeMillis() - lastClaim >= 1500L) claim();
    };
    private final AudioManager.AudioPlaybackCallback playback = new AudioManager.AudioPlaybackCallback() {
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
            if (!wanted || SystemClock.uptimeMillis() - lastClaim < 1500L) return;
            handler.removeCallbacks(reclaim);
            handler.postDelayed(reclaim, 350L);
        }
    };

    MediaKeyGuard(Context context, Handler handler, Predicate<KeyEvent> onKey) {
        this.context = context;
        this.handler = handler;
        this.onKey = onKey;
        audio = context.getSystemService(AudioManager.class);
    }

    void setWanted(boolean enabled) {
        if (enabled == wanted) return;
        if (!enabled) { stop(); return; }
        wanted = true;
        try {
            session = new MediaSession(context, "R08ScreenOff");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override public boolean onMediaButtonEvent(Intent intent) {
                    if (!wanted || intent == null) return false;
                    KeyEvent event = Build.VERSION.SDK_INT >= 33
                            ? intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent.class)
                            : intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                    return event != null && onKey.test(event);
                }
            }, handler);
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                            | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                    .setState(PlaybackState.STATE_PAUSED, 0, 0f).build());
            if (audio != null) {
                audio.registerAudioPlaybackCallback(playback, handler);
                watching = true;
            }
            claim();
        } catch (RuntimeException error) {
            RingInput.note("MediaSession init failed: " + error);
            stop();
        }
    }

    private void claim() {
        if (!wanted || session == null || forwarding) return;
        lastClaim = SystemClock.uptimeMillis();
        try {
            session.setActive(true);
            // A short silent clip requests the recent-audio media-button slot without audio focus.
            // Android may still choose another player; this is not a privileged interception.
            releaseSilence();
            byte[] pcm = new byte[1920];
            silence = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length).build();
            silence.write(pcm, 0, pcm.length);
            silence.setVolume(0f);
            silence.play();
            handler.postDelayed(releaseClip, 300L);
            RingInput.note("MediaSession: screen-off guard active (routing requested)");
        } catch (RuntimeException error) {
            releaseSilence();
            RingInput.note("MediaSession claim failed: " + error);
        }
    }

    private void releaseSilence() {
        handler.removeCallbacks(releaseClip);
        if (silence != null) {
            try { silence.release(); } catch (RuntimeException ignored) { }
            silence = null;
        }
    }

    void togglePlayback() {
        if (audio == null) return;
        try {
            if (session != null) {
                // Yield the media button to Android's current player for both key events.
                forwarding = true;
                session.setActive(false);
                releaseSilence();
            }
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        } catch (RuntimeException failure) {
            RingInput.note("Media play/pause failed: " + failure);
        } finally {
            if (forwarding) {
                handler.removeCallbacks(resumeAfterForwarding);
                handler.postDelayed(resumeAfterForwarding, 350L);
            }
        }
    }

    void stop() {
        wanted = false;
        forwarding = false;
        handler.removeCallbacks(resumeAfterForwarding);
        handler.removeCallbacks(reclaim);
        releaseSilence();
        if (watching && audio != null) {
            audio.unregisterAudioPlaybackCallback(playback);
            watching = false;
        }
        if (session != null) {
            session.setActive(false);
            session.release();
            session = null;
            RingInput.note("MediaSession: screen-off guard released");
        }
    }
}
