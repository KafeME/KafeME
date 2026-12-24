plugins {
    alias(libs.plugins.android.library)
}

android {
    compileSdk = 36
    ndkVersion = libs.versions.ndk.get()
    namespace = "ru.playsoftware.j2meloader"

    defaultConfig {
        minSdk = 30
        buildConfigField("boolean", "FULL_EMULATOR", "true")
        buildConfigField("String", "VERSION_NAME", "\"1.9.1-kafeme\"")
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    externalNativeBuild {
        ndkBuild {
            path = file("src/main/cpp/Android.mk")
        }
    }

    buildFeatures {
        buildConfig = true
        prefab = true
    }

    lint {
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":dexlib"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.preference)
    implementation(libs.gson)
    implementation(libs.rxandroid)
    implementation(libs.oboe)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
}
