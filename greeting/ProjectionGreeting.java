package com.baidu.carlife.ru;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import com.baidu.carlife.core.base.tts.LocalAudioDataPlayer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Random;

public final class ProjectionGreeting {
    private static final String TAG = "AmethystGreeting";
    private static final long ROUTE_SETTLE_MS = 850;
    private static final long AUDIO_READY_TIMEOUT_MS = 6_000;
    private static final long RETRY_INTERVAL_MS = 300;
    private static final int PCM_PACKET_BYTES = 4096;
    private static final int MAX_CLIP_BYTES = 320_000;
    private static final String[] CLIPS = {
        "amethyst/greeting/voice-1.pcm",
        "amethyst/greeting/voice-2.pcm",
        "amethyst/greeting/voice-3.pcm"
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Random RANDOM = new Random();
    private static final Runnable PLAY_GREETING = ProjectionGreeting::play;

    // Both lifecycle callbacks enqueue their changes on the same looper.
    private static Context projectionContext;
    private static byte[] clip;
    private static long audioDeadline;

    private ProjectionGreeting() {}

    public static void onProjectionReady(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        if (app == null) {
            return;
        }
        MAIN.post(() -> {
            if (projectionContext != null) {
                return;
            }
            projectionContext = app;
            audioDeadline = SystemClock.uptimeMillis() + AUDIO_READY_TIMEOUT_MS;
            MAIN.postDelayed(PLAY_GREETING, ROUTE_SETTLE_MS);
        });
    }

    public static void onProjectionDetached() {
        MAIN.post(() -> {
            projectionContext = null;
            clip = null;
            MAIN.removeCallbacks(PLAY_GREETING);
        });
    }

    private static void play() {
        Context app = projectionContext;
        if (app == null) {
            return;
        }
        try {
            if (clip == null) {
                clip = loadClip(app);
            }
            AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (audio != null && audio.getMode() == AudioManager.MODE_NORMAL
                    && LocalAudioDataPlayer.getInstance().tryPlayGreeting(clip)) {
                clip = null;
                return;
            }
            if (SystemClock.uptimeMillis() + RETRY_INTERVAL_MS < audioDeadline) {
                MAIN.postDelayed(PLAY_GREETING, RETRY_INTERVAL_MS);
            } else {
                clip = null;
                Log.d(TAG, "CarLife audio was unavailable for this greeting");
            }
        } catch (IOException | RuntimeException | LinkageError failure) {
            clip = null;
            Log.d(TAG, "Greeting unavailable: " + failure.getClass().getSimpleName());
        }
    }

    private static byte[] loadClip(Context context) throws IOException {
        try (InputStream input = context.getAssets().open(CLIPS[RANDOM.nextInt(CLIPS.length)]);
             ByteArrayOutputStream pcm = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[PCM_PACKET_BYTES];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (pcm.size() + count > MAX_CLIP_BYTES) {
                    throw new IOException("Greeting is too long");
                }
                pcm.write(buffer, 0, count);
            }
            if (pcm.size() == 0 || (pcm.size() & 1) != 0) {
                throw new IOException("Invalid PCM clip");
            }
            int audioPackets = (pcm.size() + PCM_PACKET_BYTES - 1) / PCM_PACKET_BYTES;
            // Reserve a silent packet at either end for the native channel's setup and drain.
            byte[] framed = new byte[(audioPackets + 2) * PCM_PACKET_BYTES];
            System.arraycopy(pcm.toByteArray(), 0, framed, PCM_PACKET_BYTES, pcm.size());
            return framed;
        }
    }
}
