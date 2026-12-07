# Feature keep rules come from :core's consumer-rules.pro. Add app-only rules here.
# MuPDF's Java classes are called from its native code.
-keep class com.artifex.mupdf.fitz.** { *; }
