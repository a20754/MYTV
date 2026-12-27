package pt.minhatv.player;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

final class Playback {
    /** Usa primeiro o FFmpeg no áudio: há boxes sem descodificador para alguns formatos. */
    static androidx.media3.exoplayer.RenderersFactory renderers(android.content.Context c) {
        return new androidx.media3.exoplayer.DefaultRenderersFactory(c)
                .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true);
    }

    /** Alguns servidores enviam HLS sem o indicar no endereço: tenta outra vez como HLS. */
    static boolean retryAsHls(Player player, PlaybackException error) {
        MediaItem item = player.getCurrentMediaItem();
        if (error.errorCode != PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || item == null || item.localConfiguration == null
                || item.localConfiguration.mimeType != null) return false;
        player.setMediaItem(item.buildUpon().setMimeType(MimeTypes.APPLICATION_M3U8).build());
        player.prepare();
        player.play();
        return true;
    }
}
