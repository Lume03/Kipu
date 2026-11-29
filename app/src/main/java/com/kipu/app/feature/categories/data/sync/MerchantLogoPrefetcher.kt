package com.kipu.app.feature.categories.data.sync

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Enqueues an asynchronous image prefetch for a preview merchant logo URL. */
interface MerchantLogoPrefetcher {
    fun prefetch(url: String?)
}

object NoOpMerchantLogoPrefetcher : MerchantLogoPrefetcher {
    override fun prefetch(url: String?) = Unit
}

@Singleton
class CoilMerchantLogoPrefetcher @Inject constructor(
    @ApplicationContext private val context: Context,
) : MerchantLogoPrefetcher {
    override fun prefetch(url: String?) {
        val clean = url?.trim()?.takeIf { it.startsWith("https://") } ?: return
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(clean)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .networkCachePolicy(CachePolicy.ENABLED)
                .build()
            SingletonImageLoader.get(context).enqueue(request)
        }
    }
}
