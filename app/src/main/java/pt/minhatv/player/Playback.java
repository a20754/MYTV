package pt.minhatv.player;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

final class Playback {
    /** Usa primeiro o FFmpeg no áudio: há boxes sem descodificador para alguns formatos. */
    static androidx.media3.exoplayer.RenderersFactory renderers(android.content.Context c) {
        return new androidx.media3.exoplayer.DefaultRenderersFactory(c) {
            @Override
            protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(
                    android.content.Context context, boolean floatOutput, boolean trackParams) {
                // Só PCM estéreo: assim a voz (canal central do 5.1) não se perde na TV.
                return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder()
                        .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{stereo()})
                        .build();
            }
        }
                .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true);
    }

    /** Mistura para estéreo; cada par é {esquerda, direita} por canal de entrada. */
    private static androidx.media3.common.audio.ChannelMixingAudioProcessor stereo() {
        androidx.media3.common.audio.ChannelMixingAudioProcessor mixer =
                new androidx.media3.common.audio.ChannelMixingAudioProcessor();
        float[] l = {.5f, 0}, r = {0, .5f}, centre = {.45f, .45f}, bass = {0, 0},
                sl = {.3f, 0}, sr = {0, .3f}, back = {.25f, .25f};
        add(mixer, 1, 1, new float[]{1});
        add(mixer, 2, 2, new float[]{1, 0, 0, 1});
        downmix(mixer, l, r, centre);
        downmix(mixer, l, r, sl, sr);
        downmix(mixer, l, r, centre, sl, sr);
        downmix(mixer, l, r, centre, bass, sl, sr);
        downmix(mixer, l, r, centre, bass, back, sl, sr);
        downmix(mixer, l, r, centre, bass, sl, sr, sl, sr);
        return mixer;
    }

    private static void downmix(androidx.media3.common.audio.ChannelMixingAudioProcessor mixer, float[]... in) {
        float[] m = new float[in.length * 2];
        for (int i = 0; i < in.length; i++) {
            m[i * 2] = in[i][0];
            m[i * 2 + 1] = in[i][1];
        }
        add(mixer, in.length, 2, m);
    }

    private static void add(androidx.media3.common.audio.ChannelMixingAudioProcessor mixer,
                            int in, int out, float[] m) {
        mixer.putChannelMixingMatrix(new androidx.media3.common.audio.ChannelMixingMatrix(in, out, m));
    }

    private static final int MAX_TRIES = 4;
    private static String lastChannel = "";
    private static int tries;
    private static long lastError;
    /** Canal em que o servidor não entregou uma playlist HLS válida: não volta a ser tentado assim. */
    private static String noHls = "";

    private static String channelOf(String url) {
        return url.replaceAll("\\.(ts|m3u8)(?=$|\\?)", "");
    }

    /**
     * Tenta recuperar sozinho: primeiro como HLS, depois alterna entre .ts e .m3u8 (canais em direto)
     * e volta a pedir, com pausas cada vez maiores. Devolve false quando já não há mais a tentar.
     */
    static boolean recover(Player player, PlaybackException error) {
        if (retryAsHls(player, error)) return true;
        MediaItem item = player.getCurrentMediaItem();
        if (item == null || item.localConfiguration == null) return false;
        android.net.Uri uri = item.localConfiguration.uri;
        String url = uri.toString();
        String channel = channelOf(url);
        long now = android.os.SystemClock.elapsedRealtime();
        // Outro canal, ou passou muito tempo desde o último erro: recomeça a contagem.
        if (!channel.equals(lastChannel) || now - lastError > 60000) tries = 0;
        lastChannel = channel;
        lastError = now;
        if (++tries > MAX_TRIES) return false;
        boolean film = url.contains("/movie/") || url.contains("/series/");
        // Playlist inválida: o HLS não serve neste canal, volta ao .ts e fica lá.
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) {
            noHls = channel;
            if (!film) url = url.replaceFirst("\\.m3u8(?=$|\\?)", ".ts");
        } else if (!film && tries % 2 == 1) {
            if (url.matches(".*\\.m3u8($|\\?.*)")) {
                url = url.replaceFirst("\\.m3u8(?=$|\\?)", ".ts");
            } else if (!channel.equals(noHls)) {
                url = url.replaceFirst("\\.ts(?=$|\\?)", ".m3u8");
            }
        }
        final MediaItem next = MediaItem.fromUri(url);
        new android.os.Handler(player.getApplicationLooper()).postDelayed(() -> {
            if (player.getCurrentMediaItem() != item) return; // entretanto mudou de canal
            player.setMediaItem(next);
            player.prepare();
            player.play();
        }, 1000L * tries);
        return true;
    }

    /** Alguns servidores enviam HLS sem o indicar no endereço: tenta outra vez como HLS. */
    static boolean retryAsHls(Player player, PlaybackException error) {
        MediaItem item = player.getCurrentMediaItem();
        if (error.errorCode != PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || item == null || item.localConfiguration == null
                || item.localConfiguration.mimeType != null
                || channelOf(item.localConfiguration.uri.toString()).equals(noHls)) return false;
        player.setMediaItem(item.buildUpon().setMimeType(MimeTypes.APPLICATION_M3U8).build());
        player.prepare();
        player.play();
        return true;
    }
}
