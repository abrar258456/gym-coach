package com.company.gymme.data.exercise

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

fun interface BundledLibrarySource {
    fun read(): String
}

@Module
@InstallIn(SingletonComponent::class)
object BundledLibraryModule {
    @Provides
    fun provideBundledLibrarySource(@ApplicationContext context: Context): BundledLibrarySource =
        BundledLibrarySource { context.assets.open("exercises.json").use { it.readBytes().toString(Charsets.UTF_8) } }
}
