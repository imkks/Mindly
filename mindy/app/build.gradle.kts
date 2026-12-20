plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.evertrail.mindy"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.evertrail.mindy"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.environmentVariable("APP_VERSION_CODE").orNull?.toIntOrNull() ?: 1
        versionName = providers.environmentVariable("APP_VERSION_NAME").orNull?.ifBlank { null } ?: "1.0.0"
    }

    val keystorePath = providers.environmentVariable("KEYSTORE_PATH").orNull
    val keystorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
    val keyAlias = providers.environmentVariable("KEY_ALIAS").orNull
    val keyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
    val hasReleaseSigning = !keystorePath.isNullOrBlank() &&
        !keystorePassword.isNullOrBlank() &&
        !keyAlias.isNullOrBlank() &&
        !keyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:neuro"))
    implementation(project(":core:sensory"))
    implementation(project(":core:data"))
    implementation(project(":engine:gamehost"))

    // 5 feature modules auto-register all games via Hilt @IntoSet
    implementation(project(":games:speed"))
    implementation(project(":games:focus"))
    implementation(project(":games:memory"))
    implementation(project(":games:flexibility"))
    implementation(project(":games:logic"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
