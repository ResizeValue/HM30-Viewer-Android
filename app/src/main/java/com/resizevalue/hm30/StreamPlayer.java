package com.resizevalue.hm30;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.interfaces.IVLCVout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class StreamPlayer {
    interface Listener {
        void onVideoSize(int width, int height, float aspect);
        void onFrame();
        void onFailure();
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService shutdown = Executors.newSingleThreadExecutor();
    private final Context context;
    private final TextureView surface;
    private final Listener listener;
    private LibVLC vlc;
    private MediaPlayer player;
    private Media media;
    private long lastFrame;
    private int pictures;
    private boolean received;

    StreamPlayer(Context context, TextureView surface, Listener listener) {
        this.context = context.getApplicationContext();
        this.surface = surface;
        this.listener = listener;
    }

    void start(String url, boolean tcp) {
        stop();
        if (vlc == null) vlc = new LibVLC(context, new ArrayList<>(Arrays.asList(
            "--no-audio", "--no-spu", "--no-osd", "--text-renderer=none", "--network-caching=250",
            "--no-video-title-show", "--stats")));
        MediaPlayer current = new MediaPlayer(vlc);
        player = current;
        media = new Media(vlc, Uri.parse(url));
        media.setHWDecoderEnabled(true, false);
        media.addOption(tcp ? ":rtsp-tcp" : ":no-rtsp-tcp");
        media.addOption(":network-caching=250");
        current.setMedia(media);
        current.setEventListener(event -> {
            if (event.type == MediaPlayer.Event.EncounteredError || event.type == MediaPlayer.Event.EndReached)
                ui.post(() -> { if (player == current) listener.onFailure(); });
        });
        IVLCVout output = current.getVLCVout();
        output.setVideoView(surface);
        output.attachViews((vout, w, h, vw, vh, sn, sd) -> {
            if (player != current || vw <= 0 || vh <= 0) return;
            float ratio = sn > 0 && sd > 0 ? (float) sn / sd : 1;
            listener.onVideoSize(vw, vh, ratio * vw / vh);
        });
        resize(surface.getWidth(), surface.getHeight());
        received = false;
        pictures = 0;
        lastFrame = SystemClock.elapsedRealtime();
        current.play();
        ui.postDelayed(poll, 300);
    }

    void resize(int w, int h) {
        if (player != null && w > 0 && h > 0) player.getVLCVout().setWindowSize(w, h);
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            IMedia.Stats stats = media.getStats();
            long now = SystemClock.elapsedRealtime();
            if (stats != null && stats.displayedPictures > pictures) {
                pictures = stats.displayedPictures;
                lastFrame = now;
                if (!received) {
                    received = true;
                    IMedia.VideoTrack track = player.getCurrentVideoTrack();
                    if (track != null && track.height > 0 && track.width > 0) {
                        float sar = track.sarNum > 0 && track.sarDen > 0 ? (float) track.sarNum / track.sarDen : 1;
                        listener.onVideoSize(track.width, track.height, sar * track.width / track.height);
                    }
                    listener.onFrame();
                }
            }
            long timeout = received ? 5000 : stats != null && stats.demuxReadBytes > 0 ? 20000 : 6000;
            if (now - lastFrame >= timeout) {
                listener.onFailure();
                return;
            }
            ui.postDelayed(this, received ? 750 : 300);
        }
    };

    void stop() {
        ui.removeCallbacksAndMessages(null);
        if (player == null) return;
        MediaPlayer old = player;
        Media source = media;
        player = null;
        media = null;
        old.setEventListener(null);
        old.getVLCVout().detachViews();
        // RTSP teardown can block while a disconnected camera times out.
        shutdown.execute(() -> {
            old.stop();
            old.release();
            source.release();
        });
    }

    void release() {
        stop();
        if (vlc != null) shutdown.execute(vlc::release);
        shutdown.shutdown();
    }
}
