package frb.axtra.network;

import android.content.Context;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * A plugin written in Java, compiled with the SDK's tests: if any part of the API a plugin
 * touches cannot be used from Java, this file stops the build.
 */
public final class JavaSource implements BlockingNetworkSource {
    static final String SCHEME = "javademo";

    private final NetTrack song = new NetTrack(NetUris.of(SCHEME, "1"), "Java", "Demo", 1000L, null);

    @Override
    public List<NetResult> search(String query, NetKind kind) {
        return Collections.singletonList(new NetResult.Song(song));
    }

    @Override
    public NetList playlist(String id) {
        return new NetList(id, "Mix", null, Collections.singletonList(song));
    }

    @Override
    public NetList album(String id) {
        return new NetList(id, "Album", "Demo", Collections.singletonList(song), NetList.Kind.ALBUM);
    }

    @Override
    public NetArtist artist(String id) throws IOException {
        throw new IOException("no artists here");
    }

    @Override
    public NetTrack song(String uri) {
        return song;
    }

    @Override
    public List<NetTrack> similar(String uri) {
        return Collections.emptyList();
    }

    @Override
    public NetStream stream(String uri) {
        return new NetStream("https://music.example.com/" + NetUris.idOf(uri), "audio/flac", 0, -1L, 3600L);
    }

    @Override
    public NetLink link(String text) {
        return null;
    }

    /** The provider a Java plugin declares in its manifest. */
    public static final class Provider extends NetworkSourceProvider {
        @Override
        protected NetworkSource createSource() {
            return NetworkSources.blocking(new JavaSource());
        }

        @Override
        protected boolean admits(String callingPackage) {
            return callingPackage != null;
        }
    }

    /** What a Java plugin's own screen asks of the phone. */
    static boolean hostReady(Context context) {
        return NetworkHost.status(context) == NetworkHost.Status.READY && NetworkHost.preferred(context) != null;
    }
}
