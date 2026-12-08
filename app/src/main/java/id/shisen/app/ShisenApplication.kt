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
        LocaleHelper.onAttach(this)
        HttpClientProvider.init(this)
        AppSettings.refresh(this)
        UpdateApkStore.cleanupOldUpdates(this)
        EpisodeDownloadManager.getInstance(this).ensureInitializedAsync()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { HttpClientProvider.getClient() }
            .crossfade(true)
            .build()
    }
}
