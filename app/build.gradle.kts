plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services)
}

kotlin {
    jvmToolchain(17)
}

android {
    namespace = "com.company.gymme"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.company.gymme"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // MigrationTestHelper reads the exported Room schemas from assets. Robolectric unit tests only see the
    // merged assets of the debug variant (the "test" source set is ignored), so the schemas ride along in
    // debug builds only; release builds never contain them.
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// The release variant has no schema assets (see sourceSets above), so the migration test runs on debug only.
tasks.withType<Test>().matching { it.name == "testReleaseUnitTest" }.configureEach {
    exclude("**/MigrationTest*")
}

// library/exercises.json and library/templates.json are the single source; the assets copies are generated (and git-ignored).
val copyLibraryAssets by tasks.registering(Copy::class) {
    from(rootProject.layout.projectDirectory.file("library/exercises.json"))
    from(rootProject.layout.projectDirectory.file("library/templates.json"))
    into(layout.projectDirectory.dir("src/main/assets"))
}

tasks.named("preBuild") {
    dependsOn(copyLibraryAssets)
}

// Unit tests read the library files directly, so editing them must invalidate the up-to-date check.
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("library/exercises.json"))
    inputs.file(rootProject.file("library/tokens.json"))
    inputs.file(rootProject.file("library/exercises.lock.json"))
    inputs.file(rootProject.file("library/templates.json"))
    inputs.file(rootProject.file("library/plan-validation-cases.json"))
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.youtube.player)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    implementation(libs.work.runtime.ktx)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)
    testImplementation(libs.work.testing)
    testImplementation(libs.room.testing)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.functions)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.guava)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.vico.compose.m3)
    implementation(libs.kotlinx.coroutines.play.services)
}
