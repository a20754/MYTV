package pt.minhatv.player;

import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Canais e rádios em direto: se o stream der erro, terminar, ficar a carregar ou congelar (por
 * exemplo quando o servidor o reinicia), pede um endereço novo e volta a ligar. Não desiste
 * enquanto o canal estiver aberto.
 */
final class Reconnect implements Player.Listener {
    /** Tempo máximo sem avançar enquanto carrega ou depois de uma religação. */
    private static final long STALL = 15000;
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
    private final Runnable attempt;
    private final Runnable check = this::checkProgress;
    private long lastProgress = -1, lastChange;
    private boolean waiting, watching;
    private int tries;

    Reconnect(ExoPlayer player, Runnable restart, Runnable warn) {
        this.player = player;
        this.restart = restart;
        this.warn = warn;
        attempt = () -> {
            waiting = false;
            // Dá tempo ao novo endereço; se não chegar nada, o vigia volta a tentar.
            lastProgress = -1;
            lastChange = now();
            this.restart.run();
        };
    }

    /** Ao mudar de canal ou sair: esquece as tentativas pendentes. */
    void cancel() {
        handler.removeCallbacksAndMessages(null);
        waiting = false;
        watching = false;
        tries = 0;
    }

    /** Também usado quando não se conseguiu obter o endereço novo. */
    void schedule() {
        watch();
        if (waiting) return;
        if (tries == WARN_AFTER) warn.run();
        waiting = true;
        handler.postDelayed(attempt, Math.min(15000L, 2000L << Math.min(tries, 3)));
        tries++;
    }

    private static long now() {
        return android.os.SystemClock.elapsedRealtime();
    }

    /** O vigia fica ligado até cancel(), seja qual for o estado do leitor. */
    private void watch() {
        if (watching) return;
        watching = true;
        lastProgress = -1;
        lastChange = now();
        handler.postDelayed(check, CHECK);
    }

    /** Fotogramas já mostrados; sem vídeo (rádios), a posição da reprodução. */
    private long progress() {
        DecoderCounters video = player.getVideoDecoderCounters();
        if (video == null) return player.getCurrentPosition();
        video.ensureUpdated();
        return (long) video.renderedOutputBufferCount + video.droppedBufferCount;
    }

    private void checkProgress() {
        handler.postDelayed(check, CHECK);
        long now = now();
        if (!player.getPlayWhenReady() || player.getMediaItemCount() == 0
                || player.getPlaybackSuppressionReason() != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            lastChange = now; // em pausa ou sem canal não conta
            return;
        }
        boolean ready = player.getPlaybackState() == Player.STATE_READY;
        long progress = progress();
        if (ready && progress != lastProgress) {
            if (lastProgress >= 0) {
                // Voltou sozinho: já não é preciso religar.
                tries = 0;
                waiting = false;
                handler.removeCallbacks(attempt);
            }
            lastProgress = progress;
            lastChange = now;
        } else if (!waiting && now - lastChange >= (ready ? FREEZE : STALL)) {
            reason = ready ? "imagem parada" : "a carregar sem receber vídeo";
            schedule();
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        watch();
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
        if (state == Player.STATE_BUFFERING || state == Player.STATE_READY) {
            watch();
        } else if (state == Player.STATE_ENDED) {
            reason = "o stream terminou";
            schedule();
        }
    }
}
