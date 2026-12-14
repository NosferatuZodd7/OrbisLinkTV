# session-jni.c calls onNativeEvent(int, int, int) by name on the listener it is given.
-keep interface io.github.nosferatuzodd7.orbislinktv.remoteplay.session.NativeSessionEvents { *; }
-keepclassmembers class * implements io.github.nosferatuzodd7.orbislinktv.remoteplay.session.NativeSessionEvents {
    void onNativeEvent(int, int, int);
}
# audio-decoder.c creates PcmSink and calls open, write and close by name.
-keep class io.github.nosferatuzodd7.orbislinktv.remoteplay.session.PcmSink {
    <init>();
    void open(int, int);
    void write(java.nio.ByteBuffer, int);
    void close();
}
