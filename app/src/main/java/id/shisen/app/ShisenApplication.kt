package id.shisen.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.AppSettings
import id.shisen.app.util.LocaleHelper
import id.shisen.app.util.UpdateApkStore

class ShisenApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        runCatching { LocaleHelper.onAttach(this) }
        runCatching { HttpClientProvider.init(this) }
        runCatching { AppSettings.refresh(this) }
        runCatching { UpdateApkStore.cleanupOldUpdates(this) }
        runCatching { EpisodeDownloadManager.getInstance(this).ensureInitializedAsync() }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { HttpClientProvider.getClient() }
            .crossfade(true)
            .build()
    }
}
