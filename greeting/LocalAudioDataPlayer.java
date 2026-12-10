package com.baidu.carlife.core.base.tts;

// Compile-time declarations for CarLife classes supplied by classes2.dex.
public abstract class LocalAudioDataPlayer {
    public static native LocalAudioDataPlayer getInstance();
    public abstract boolean tryPlayGreeting(byte[] pcm);
}
