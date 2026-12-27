package io.github.exulansis404.callrecorder.shizuku;

import android.os.ParcelFileDescriptor;

interface ICallCapture {
    /** Opens the call audio. Returns a stream of 16 kHz mono 16-bit PCM, or null if unavailable. */
    ParcelFileDescriptor start(boolean internetCall) = 1;

    void stop() = 2;

    /** True once any sound from the other person has been captured. */
    boolean hearsOtherSide() = 3;

    /** Transaction code reserved by Shizuku for shutting the process down. */
    void destroy() = 16777114;
}
