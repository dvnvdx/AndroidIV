# The Shizuku user service is loaded reflectively in another process.
-keep class dev.dvnvdx.androidiv.app.shizuku.PrivilegedFileService { *; }
-keep class dev.dvnvdx.androidiv.ipc.** { *; }
-keep interface dev.dvnvdx.androidiv.ipc.** { *; }
