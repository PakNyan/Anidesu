package id.shisen.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.AppSettings
import id.shisen.app.util.LocaleHelper
import id.shisen.app.util.UpdateApkStore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AnidesuApplication : Application(), ImageLoaderFactory {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        runCatching { LocaleHelper.onAttach(this) }
        runCatching { HttpClientProvider.prepare(this) }
        runCatching { AppSettings.refresh(this) }
        runCatching { EpisodeDownloadManager.getInstance(this).ensureInitializedAsync() }
        appScope.launch {
            runCatching { deleteSharedPreferences("shisen_ai_preferences") }
            runCatching { deleteSharedPreferences("shisen_secure_store") }
            runCatching { deleteSharedPreferences("menatap_prefs") }
            runCatching { deleteSharedPreferences("menatap_update_prefs") }
            runCatching { HttpClientProvider.init(this@AnidesuApplication) }
            runCatching { UpdateApkStore.cleanupOldUpdates(this@AnidesuApplication) }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { HttpClientProvider.getClient() }
            .crossfade(true)
            .build()
    }
}
