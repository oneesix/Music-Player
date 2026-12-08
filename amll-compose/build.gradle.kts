import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// AMLL lyric renderer (Jetpack Compose port of Apple Music-like Lyrics), AGPL-3.0, see LICENSE.
// Upstream is multiplatform; only the Android target is built here and the sources are unchanged.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kmp.android.library)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    androidLibrary {
        namespace = "com.leejlredstar.amll.compose"
        compileSdk = project.libs.versions.app.build.compileSDKVersion.get().toInt()
        minSdk = project.libs.versions.app.build.minimumSDK.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.cmp.runtime)
            implementation(libs.cmp.foundation)
            implementation(libs.cmp.ui)
            implementation(libs.cmp.material3)
            implementation(libs.coil.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.xmlutil.core)
        }
    }
}
