-keep class it.cesa028.cassaforte.** { *; }

# Nessun messaggio di log nella build pubblicata (diagnostica solo nella build di prova).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}
