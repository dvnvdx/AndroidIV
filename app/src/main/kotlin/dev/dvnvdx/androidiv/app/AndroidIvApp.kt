package dev.dvnvdx.androidiv.app

import android.app.Application
import android.content.Context
import dev.dvnvdx.androidiv.app.data.AppPreferences
import dev.dvnvdx.androidiv.app.data.KeyStoreRepository
import dev.dvnvdx.androidiv.app.shizuku.ShizukuController
import java.io.File

class AndroidIvApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Long-lived dependencies shared by the UI and the view model. */
class AppContainer(context: Context) {
    val preferences = AppPreferences(context)
    val keys = KeyStoreRepository(context)
    val shizuku = ShizukuController(context)
    val workDir: File = File(context.cacheDir, "work").apply { mkdirs() }
}
