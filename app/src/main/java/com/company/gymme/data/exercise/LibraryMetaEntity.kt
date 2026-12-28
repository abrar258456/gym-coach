package com.company.gymme.data.exercise

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity("library_meta")
data class LibraryMetaEntity(
    @PrimaryKey val key: String = "exercises",
    val version: Int,
)
