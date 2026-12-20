# Mapsforge reads render themes (XML) and symbols (SVG) through reflection-style lookups; keep it whole (small).
-keep class org.mapsforge.** { *; }
-keep class com.caverock.androidsvg.** { *; }
-dontwarn org.mapsforge.**
-dontwarn com.caverock.androidsvg.**
-dontwarn javax.xml.stream.**
-dontwarn org.kxml2.**
-dontwarn org.xmlpull.**
