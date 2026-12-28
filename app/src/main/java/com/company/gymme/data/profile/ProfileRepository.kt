package com.company.gymme.data.profile

import com.company.gymme.data.local.OnboardingDraftDao
import com.company.gymme.data.local.ProfileDao
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.local.toProfile
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.profile.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ProfileRepository @Inject constructor(
    private val dao: ProfileDao,
    private val draftDao: OnboardingDraftDao,
    private val remote: ProfileRemoteDataSource,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) {
    fun observe(uid: String): Flow<Profile?> = dao.observe(uid).map { it?.toProfile() }

    suspend fun getLocal(uid: String): Profile? = dao.get(uid)?.toProfile()

    suspend fun save(profile: Profile) {
        dao.upsert(profile.copy(updatedAt = clock.now()).toEntity(SyncState.PENDING))
        syncScheduler.syncNow()
    }

    suspend fun fetchRemote(uid: String): RemoteFetch = remote.fetch(uid)

    suspend fun storeFromRemote(profile: Profile) {
        dao.upsert(profile.toEntity(SyncState.SYNCED))
    }

    suspend fun hasPending(uid: String): Boolean = dao.get(uid)?.syncState == SyncState.PENDING

    suspend fun clearLocal() {
        dao.deleteAll()
        draftDao.deleteAll()
    }
}
