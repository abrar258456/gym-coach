package com.company.gymme.data.gym

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class GymMachineDaoTest {
    private lateinit var db: GymDatabase
    private lateinit var dao: GymMachineDao

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).allowMainThreadQueries().build()
        dao = db.gymMachineDao()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun row(
        id: String,
        uid: String = "u1",
        deleted: Boolean = false,
        state: SyncState = SyncState.PENDING,
        createdAt: Long = 1,
    ) = GymMachineEntity(
        id = id, uid = uid, name = "M $id", exerciseIdsJson = "[]", source = "MANUAL", confidence = null,
        localPhotoPath = null, localStickerPath = null, photoUrl = null, stickerPhotoUrl = null,
        deleted = deleted, everSynced = false, createdAt = createdAt, updatedAt = 5, syncState = state,
    )

    @Test fun observeAllHidesDeletedAndOtherUsers() = runTest {
        dao.upsert(row("a", createdAt = 1))
        dao.upsert(row("b", createdAt = 2))
        dao.upsert(row("gone", deleted = true))
        dao.upsert(row("other", uid = "u2"))
        assertThat(dao.observeAll("u1").first().map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(dao.observe("gone").first()).isNull()
        assertThat(dao.get("gone")).isNotNull()
    }

    @Test fun insertIfAbsentNeverReplaces() = runTest {
        dao.upsert(row("a").copy(name = "local"))
        dao.insertIfAbsent(listOf(row("a").copy(name = "pulled"), row("b")))
        assertThat(dao.get("a")!!.name).isEqualTo("local")
        assertThat(dao.get("b")).isNotNull()
    }

    @Test fun pendingIncludesTombstonesButNotSyncedRows() = runTest {
        dao.upsert(row("a"))
        dao.upsert(row("t", deleted = true))
        dao.upsert(row("s", state = SyncState.SYNCED))
        assertThat(dao.pending("u1").map { it.id }).containsExactly("a", "t")
        assertThat(dao.hasPending("u1")).isTrue()
        assertThat(dao.hasPending("u2")).isFalse()
    }

    @Test fun deleteRowAndDeleteAll() = runTest {
        dao.upsert(row("a"))
        dao.upsert(row("b"))
        dao.deleteRow("a")
        assertThat(dao.get("a")).isNull()
        dao.deleteAll()
        assertThat(dao.get("b")).isNull()
    }
}
