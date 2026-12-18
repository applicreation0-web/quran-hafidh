package com.quransafeguard.hifz.preview;

import java.io.IOException;

/** No network transport is linked into the standard offline edition. */
final class QuranHiveClipSource {
    static byte[] download(QuranHiveWordReference ref,QuranHiveAudioRequest request) throws IOException {
        request.checkActive();
        throw new IOException("Uncached reference is unavailable in the offline edition");
    }
}
