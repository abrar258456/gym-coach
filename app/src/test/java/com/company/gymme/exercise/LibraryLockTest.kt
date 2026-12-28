package com.company.gymme.exercise

import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.security.MessageDigest

/** Guards library/exercises.lock.json: content changes need a version bump, released ids never disappear. */
class LibraryLockTest {

    private val bytes by lazy { repoFile("library/exercises.json").readBytes() }
    private val library by lazy { ExerciseLibraryJson.parse(bytes.decodeToString()) }
    private val lock by lazy { Json.parseToJsonElement(repoFile("library/exercises.lock.json").readText()).jsonObject }

    private fun sha256(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test fun contentChangeBumpsLibraryVersion() {
        val lockedVersion = lock.getValue("libraryVersion").jsonPrimitive.int
        assertThat(library.libraryVersion).isAtLeast(lockedVersion)
        if (sha256(bytes) != lock.getValue("sha256").jsonPrimitive.content) {
            assertWithMessage("content changed: bump libraryVersion and update exercises.lock.json")
                .that(library.libraryVersion).isGreaterThan(lockedVersion)
        }
    }

    @Test fun releasedIdsStillExist() {
        val released = lock.getValue("releasedIds").jsonArray.map { it.jsonPrimitive.content }
        assertThat(released).isNotEmpty()
        assertWithMessage("released exercise ids must never be removed or renamed")
            .that(library.exercises.map { it.id }).containsAtLeastElementsIn(released)
    }
}
