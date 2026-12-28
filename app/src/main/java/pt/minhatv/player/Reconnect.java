package pt.minhatv.player;

import android.os.Handler;
import android.os.Looper;

import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.HttpDataSource;

/**
 * Canais e rádios em direto: se o stream der erro, terminar, ficar a carregar ou congelar (por
 * exemplo quando o servidor o reinicia), pede um endereço novo e volta a ligar. Não desiste
 * enquanto o canal estiver aberto.
 */
final class Reconnect implements Player.Listener {
    /** Tempo máximo a carregar antes de se considerar que o stream parou. */
    private static final long STALL = 10000;
    /** Tempo máximo com a imagem (ou o som, nas rádios) sem avançar. */
    private static final long FREEZE = 6000;
    private static final long CHECK = 1000;
    /** Ao fim destas tentativas avisa uma vez, e continua a tentar. */
    private static final int WARN_AFTER = 0;
    /** Último motivo da falha, para mostrar no ecrã (nunca inclui o endereço). */
    String reason = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExoPlayer player;
    private final Runnable restart, warn;
    private final Runnable stalled = () -> {
        reason = "a carregar sem receber vídeo";
        schedule();
    };
    private final Runnable attempt;
    private final Runnable check = this::checkFrozen;
    private long lastProgress = -1, lastChange;
    private boolean waiting;
    private int tries;

    Reconnect(ExoPlayer player, Runnable restart, Runnable warn) {
        this.player = player;
        this.restart = restart;
        this.warn = warn;
        attempt = () -> {
            waiting = false;
            this.restart.run();
        };
    }

    /** Ao mudar de canal ou sair: esquece as tentativas pendentes. */
    void cancel() {
        handler.removeCallbacksAndMessages(null);
        waiting = false;
        tries = 0;
    }

    /** Também usado quando não se conseguiu obter o endereço novo. */
    void schedule() {
        handler.removeCallbacks(stalled);
        if (waiting) return;
        handler.removeCallbacks(check);
        if (tries == WARN_AFTER) warn.run();
        waiting = true;
        handler.postDelayed(attempt, Math.min(15000L, 2000L << Math.min(tries, 3)));
        tries++;
    }

    /** Fotogramas já mostrados; sem vídeo (rádios), a posição da reprodução. */
    private long progress() {
        DecoderCounters video = player.getVideoDecoderCounters();
        if (video == null) return player.getCurrentPosition();
        video.ensureUpdated();
        return (long) video.renderedOutputBufferCount + video.droppedBufferCount;
    }

    private void checkFrozen() {
        long now = android.os.SystemClock.elapsedRealtime();
        long progress = progress();
        if (!player.isPlaying()) {
            lastChange = now; // em pausa não conta
        } else if (progress != lastProgress) {
            if (lastProgress >= 0) tries = 0;
            lastProgress = progress;
            lastChange = now;
        } else if (now - lastChange >= FREEZE) {
            reason = "imagem parada";
            schedule();
            return;
        }
        handler.postDelayed(check, CHECK);
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        handler.removeCallbacks(stalled);
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        reason = error.getErrorCodeName();
        if (error.getCause() instanceof HttpDataSource.InvalidResponseCodeException) {
            reason = "o servidor respondeu "
                    + ((HttpDataSource.InvalidResponseCodeException) error.getCause()).responseCode;
        }
        if (!Playback.recover(player, error)) schedule();
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        handler.removeCallbacks(stalled);
        handler.removeCallbacks(check);
        if (state == Player.STATE_BUFFERING) handler.postDelayed(stalled, STALL);
        else if (state == Player.STATE_ENDED) {
            reason = "o stream terminou";
            schedule();
        }
        else if (state == Player.STATE_READY) {
            handler.removeCallbacks(attempt);
            waiting = false;
            lastProgress = -1;
            lastChange = android.os.SystemClock.elapsedRealtime();
            handler.postDelayed(check, CHECK);
        }
    }
}
