package com.company.gymme.testing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import com.company.gymme.data.local.GymDatabase
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * An in-memory [GymDatabase] plus the ViewModels a test creates, torn down in a safe order.
 *
 * Room resumes coroutines from its own threads; if that happens while `Dispatchers.resetMain()` runs, the
 * test fails with "Dispatchers.Main is used concurrently with setting it". [close] therefore cancels every
 * viewModelScope, waits until Room's executors are idle, and only then closes the db. Call it in `@After`
 * BEFORE `Dispatchers.resetMain()`.
 */
class ViewModelTestScope(context: Context) {
    private val queryExecutor = executor(4)
    private val transactionExecutor = executor(1)
    private val store = ViewModelStore()
    private var count = 0

    val db: GymDatabase = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor(queryExecutor)
        .setTransactionExecutor(transactionExecutor)
        .build()

    fun <T : ViewModel> create(modelClass: Class<T>, build: () -> T): T {
        val factory = object : ViewModelProvider.Factory {
            override fun <V : ViewModel> create(modelClass: Class<V>): V = modelClass.cast(build())!!
        }
        return ViewModelProvider(store, factory)["vm${count++}", modelClass]
    }

    inline fun <reified T : ViewModel> create(noinline build: () -> T): T = create(T::class.java, build)

    fun close() {
        store.clear()
        awaitIdle()
        db.close()
        listOf(transactionExecutor, queryExecutor).forEach {
            it.shutdown()
            it.awaitTermination(5, TimeUnit.SECONDS)
        }
    }

    /** Idle = no queued or running task in either executor, seen twice in a row (activeCount is approximate). */
    private fun awaitIdle() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        var idleChecks = 0
        while (idleChecks < 2 && System.nanoTime() < deadline) {
            val idle = listOf(transactionExecutor, queryExecutor).all { it.activeCount == 0 && it.queue.isEmpty() }
            idleChecks = if (idle) idleChecks + 1 else 0
            Thread.sleep(10)
        }
    }

    private companion object {
        fun executor(threads: Int) =
            ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
    }
}
