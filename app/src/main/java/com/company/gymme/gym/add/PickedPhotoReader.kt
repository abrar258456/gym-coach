package com.company.gymme.gym.add

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Copies a photo chosen in the system photo picker into the app's own file, so it is processed like a camera capture. */
interface PickedPhotoReader {
    /** Blocking copy of [uri] into [target]; throws if the content cannot be opened or read. Call off the main thread. */
    suspend fun copy(uri: Uri, target: File)
}

class ContentResolverPhotoReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : PickedPhotoReader {
    override suspend fun copy(uri: Uri, target: File) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        try {
            input.use { src -> target.outputStream().use { src.copyTo(it) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }
}
