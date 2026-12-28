package com.company.gymme.testing

import java.io.File

/** Finds a file by repo-relative path. Gradle runs unit tests from the module dir; IDE runs may use the root. */
fun repoFile(path: String): File =
    listOf(File("../$path"), File(path)).firstOrNull { it.isFile }
        ?: error("$path not found from ${File(".").absolutePath}")
