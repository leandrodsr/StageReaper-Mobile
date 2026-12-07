# StageReaper — regras do R8 (v7.0, auditoria 7.5.2). Só o assembleRelease usa R8; o APK publicado é o debug.

# JNI do app: o nome da classe e do método nativo formam o símbolo Java_com_stagereaper_console_<Classe>_<método>.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.stagereaper.console.NativeAudioBridge { *; }
-keep class com.stagereaper.console.StudioNativeBridge { *; }
-keep class com.stagereaper.console.StudioTranscribeNative { *; }

# ONNX Runtime: a biblioteca nativa (libonnxruntime4j_jni) acha as classes Java por nome (FindClass/GetMethodID).
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# alphaTab (Kotlin transpilado do TypeScript): registra fábricas, fontes e efeitos por nome; mantido inteiro.
-keep class net.alphatab.** { *; }
-dontwarn net.alphatab.**

# Oboe é só nativo (prefab); CameraX e Compose trazem as próprias regras de consumidor.

# Enums gravados por nome (SharedPreferences, JSON do workspace e do .beatmap): valueOf/values por reflexão.
-keepclassmembers enum com.stagereaper.console.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Relatórios de erro legíveis
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
