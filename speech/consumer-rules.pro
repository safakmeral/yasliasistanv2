# R8 rules applied to apps that use :speech.

# G-12: JNI symbol names are derived from this class and its native method names.
-keep class tr.yasliasistan.speech.whisper.WhisperNative {
    native <methods>;
}

# sherpa-onnx (Turkish model): the native side reads these classes and their fields by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
