# R8 rules for Shelf's release build.

# Optimize and shrink, but keep class and method names. This is a personal app, so readable crash
# stack traces are worth more than a slightly smaller APK, and it rules out a whole class of
# problems with code that finds things by name (Retrofit, kotlinx.serialization, WorkManager).
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Retrofit reads the API interfaces and their generic return types at runtime.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-keep interface com.personal.shelf.data.remote.** { *; }
-keep class com.personal.shelf.data.remote.** { *; }

# Some libraries tell objects apart by their class. R8 can merge two similar classes into one, which
# made both home-screen widgets the same class: Glance then sent one widget's updates to the other.
# Keep each widget, worker and ViewModel its own class.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.lifecycle.ViewModel
