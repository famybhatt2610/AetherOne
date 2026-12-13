# Entry points referenced from the manifest are kept automatically; keep the
# custom views and activities explicitly for safety.
-keep class com.aether.one.MainActivity { *; }
-keep class com.aether.one.BrowserActivity { *; }
-keep class com.aether.one.ViewerActivity { *; }
-keep class com.aether.one.PlayerActivity { *; }
-keep class com.aether.one.FilesProvider { *; }
-keep class com.aether.one.HomeButtonService { *; }
-keep class com.aether.one.HudView { *; }
-keep class com.aether.one.HoloView { *; }
-allowaccessmodification
-repackageclasses ''
