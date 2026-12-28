package com.company.gymme.data.plan

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

fun interface BundledTemplatesSource {
    fun read(): String
}

@Module
@InstallIn(SingletonComponent::class)
object BundledTemplatesModule {
    @Provides
    @Singleton
    fun provideBundledTemplatesSource(@ApplicationContext context: Context): BundledTemplatesSource =
        BundledTemplatesSource { context.assets.open("templates.json").use { it.readBytes().toString(Charsets.UTF_8) } }
}
