package com.hyouka.photos

internal object NativeImageProcessor {
    private val loaded = runCatching { System.loadLibrary("photos_native") }.isSuccess
    private external fun nativeCreateThumbnail(encodedImage: ByteArray, maxDimension: Int): ByteArray?
    fun createThumbnail(encodedImage: ByteArray, maxDimension: Int): ByteArray? =
        if (!loaded) null else runCatching { nativeCreateThumbnail(encodedImage, maxDimension.coerceIn(128, 4096)) }.getOrNull()
}
