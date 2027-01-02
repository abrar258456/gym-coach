package com.company.gymme.di

import com.company.gymme.data.body.BodyMetricRemoteDataSource
import com.company.gymme.data.body.FirestoreBodyMetricRemoteDataSource
import com.company.gymme.data.group.FirestoreGroupRemoteDataSource
import com.company.gymme.data.group.GroupCodeGenerator
import com.company.gymme.data.group.GroupRemoteDataSource
import com.company.gymme.data.gym.FileMachinePhotos
import com.company.gymme.data.gym.FirebaseGymMachineRemoteDataSource
import com.company.gymme.data.gym.GymMachineRemoteDataSource
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.group.model.GroupCodes
import com.company.gymme.gym.add.AndroidNetworkStatus
import com.company.gymme.gym.add.ContentResolverPhotoReader
import com.company.gymme.gym.add.FirebaseMachineIdentifier
import com.company.gymme.gym.add.MachineIdentifier
import com.company.gymme.gym.add.NetworkStatus
import com.company.gymme.gym.add.PickedPhotoReader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.SecureRandom
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.random.asKotlinRandom

@Module
@InstallIn(SingletonComponent::class)
abstract class GymModule {
    @Binds @Singleton
    abstract fun bindMachinePhotos(impl: FileMachinePhotos): MachinePhotos

    @Binds @Singleton
    abstract fun bindMachineRemote(impl: FirebaseGymMachineRemoteDataSource): GymMachineRemoteDataSource

    @Binds @Singleton
    abstract fun bindBodyMetricRemote(impl: FirestoreBodyMetricRemoteDataSource): BodyMetricRemoteDataSource

    @Binds @Singleton
    abstract fun bindGroupRemote(impl: FirestoreGroupRemoteDataSource): GroupRemoteDataSource

    @Binds @Singleton
    abstract fun bindMachineIdentifier(impl: FirebaseMachineIdentifier): MachineIdentifier

    @Binds @Singleton
    abstract fun bindPickedPhotoReader(impl: ContentResolverPhotoReader): PickedPhotoReader

    @Binds @Singleton
    abstract fun bindNetworkStatus(impl: AndroidNetworkStatus): NetworkStatus

    companion object {
        /** For best-effort work that must outlive a screen (e.g. deleting orphaned photos). */
        @Provides @Singleton @AppScope
        fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Invite codes are the only secret of a group, so they come from a strong random source. */
        @Provides
        fun provideGroupCodeGenerator(): GroupCodeGenerator {
            val random = SecureRandom().asKotlinRandom()
            return GroupCodeGenerator { GroupCodes.generate(random) }
        }

        /** The dispatcher for blocking file/bitmap work; tests replace it with a test dispatcher. */
        @Provides @IoDispatcher
        fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher
