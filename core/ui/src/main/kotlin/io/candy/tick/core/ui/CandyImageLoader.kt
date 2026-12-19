package io.candy.tick.core.ui

import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import okhttp3.OkHttpClient

/**
 * 全局统一 Coil 3 ImageLoader 构建器：
 * 共享应用根连接池与加速拦截器、统一内存缓存上限与 SVG/GIF 解码器，便于 Application 级统一管理与内存回收。
 */
object CandyImageLoaderFactory {
    fun create(
        context: Context,
        httpClient: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context.applicationContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { httpClient }))
            add(SvgDecoder.Factory())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(AnimatedImageDecoder.Factory())
            } else {
                add(GifDecoder.Factory())
            }
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context.applicationContext, percent = 0.18)
                .build()
        }
        .build()
}
