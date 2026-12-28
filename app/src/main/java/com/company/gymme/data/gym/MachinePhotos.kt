package com.company.gymme.data.gym

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Local photo files of gym machines, one directory per machine. */
interface MachinePhotos {
    /** The directory for [machineId]'s photos; created if missing. */
    fun dirFor(machineId: String): File
    fun deleteFor(machineId: String)
    fun deleteAll()
}

class FileMachinePhotos @Inject constructor(
    @ApplicationContext private val context: Context,
) : MachinePhotos {
    private val root get() = File(context.filesDir, "machines")

    override fun dirFor(machineId: String): File = File(root, machineId).also { it.mkdirs() }

    override fun deleteFor(machineId: String) {
        File(root, machineId).deleteRecursively()
    }

    override fun deleteAll() {
        root.deleteRecursively()
    }
}
