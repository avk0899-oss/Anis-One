# PDFBox uses reflection and dynamically loads parser/font classes.
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
