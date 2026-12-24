plugins {
    alias(libs.plugins.android.library)
}

android {
    compileSdk = 36
    namespace = "ru.playsoftware.j2meloader.dexlib"

    defaultConfig {
        minSdk = 30
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    lint {
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(libs.zip4j)
    implementation(libs.asm)

    testImplementation(libs.junit)
}
