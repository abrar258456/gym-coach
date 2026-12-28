package com.company.gymme.data.body

import android.app.Application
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
class BodyMetricDaoTest {
    private lateinit var db: GymDatabase
    private val dao get() = db.bodyMetricDao()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun row(
        date: String,
        uid: String = "u1",
        deleted: Boolean = false,
        state: SyncState = SyncState.PENDING,
        updatedAt: Long = 1,
    ) = BodyMetricEntity(uid, date, 70.0, null, deleted, updatedAt, state)

    @Test fun observeLiveIsDateAscendingPerUidWithoutTombstones() = runTest {
        dao.upsert(row("2026-03-02"))
        dao.upsert(row("2026-01-05"))
        dao.upsert(row("2026-02-01", deleted = true))
        dao.upsert(row("2026-01-01", uid = "u2"))
        assertThat(dao.observeLive("u1").first().map { it.date }).containsExactly("2026-01-05", "2026-03-02").inOrder()
    }

    @Test fun upsertReplacesSameUidAndDate() = runTest {
        dao.upsert(row("2026-01-05"))
        dao.upsert(row("2026-01-05").copy(weightKg = 71.0))
        assertThat(dao.observeLive("u1").first().single().weightKg).isEqualTo(71.0)
    }

    @Test fun insertIfAbsentKeepsExistingRows() = runTest {
        dao.upsert(row("2026-01-05", deleted = true))
        dao.insertIfAbsent(
            listOf(
                row("2026-01-05", state = SyncState.SYNCED).copy(weightKg = 99.0),
                row("2026-01-06", state = SyncState.SYNCED),
            ),
        )
        assertThat(dao.get("u1", "2026-01-05")!!.deleted).isTrue()
        assertThat(dao.get("u1", "2026-01-06")).isNotNull()
    }

    @Test fun hasLiveAfterIgnoresTombstonesAndOtherUsers() = runTest {
        dao.upsert(row("2026-01-05"))
        dao.upsert(row("2026-02-01", deleted = true))
        dao.upsert(row("2026-03-01", uid = "u2"))
        assertThat(dao.hasLiveAfter("u1", "2026-01-05")).isFalse()
        assertThat(dao.hasLiveAfter("u1", "2026-01-04")).isTrue()
    }

    @Test fun pendingIncludesTombstonesAndMarkSyncedNeedsSameUpdatedAt() = runTest {
        dao.upsert(row("2026-01-05", deleted = true, updatedAt = 5))
        dao.upsert(row("2026-01-06", updatedAt = 5))
        dao.upsert(row("2026-01-07", state = SyncState.SYNCED))
        assertThat(dao.pending("u1").map { it.date }).containsExactly("2026-01-05", "2026-01-06").inOrder()
        dao.markSynced("u1", "2026-01-06", 4)
        assertThat(dao.get("u1", "2026-01-06")!!.syncState).isEqualTo(SyncState.PENDING)
        dao.markSynced("u1", "2026-01-06", 5)
        assertThat(dao.get("u1", "2026-01-06")!!.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(dao.hasPending("u1")).isTrue()
    }

    @Test fun deleteTombstoneOnlyWhenUnchanged() = runTest {
        dao.upsert(row("2026-01-05", deleted = true, updatedAt = 5))
        dao.deleteTombstone("u1", "2026-01-05", 4)
        assertThat(dao.get("u1", "2026-01-05")).isNotNull()
        dao.deleteTombstone("u1", "2026-01-05", 5)
        assertThat(dao.get("u1", "2026-01-05")).isNull()
    }
}
