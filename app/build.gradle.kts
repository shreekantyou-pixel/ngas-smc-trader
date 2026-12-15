import java.util.Properties
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.ngas.smctrader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ngas.smctrader"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "ANGEL_API_KEY", "\"${getApiKey()}\"")
        buildConfigField("String", "ANGEL_CLIENT_ID", "\"${getClientId()}\"")
        buildConfigField("String", "ANGEL_PASSWORD", "\"${getPassword()}\"")
        buildConfigField("String", "ANGEL_TOTP_SECRET", "\"${getTotpSecret()}\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.5"
    }

    packagingOptions {
        resources {
            excludes += "/META-INF/*"
        }
        jniLibs {
            pickFirsts += "libc++_shared.so"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
        freeCompilerArgs += "-Xopt-in=kotlin.RequiresOptIn"
    }
}

// Replace aapt2 binary with ARM64 version from Android SDK before resource processing
// This dynamically finds the correct cache directory
tasks.register("replaceAapt2") {
    doLast {
        val userHome = System.getProperty("user.home")
        val gradleCacheBase = File(userHome, ".gradle/caches/transforms-3")
        
        // Find the aapt2 cache directory dynamically
        val aapt2CacheDirs: Array<File> = gradleCacheBase.listFiles()?.filter { it.name.startsWith("aapt2-") }?.toTypedArray() ?: emptyArray()
        
        val systemAapt2 = File("/home/pocketlinux/Android/Sdk/build-tools/35.0.1/aapt2")
        
        if (systemAapt2.exists()) {
            for (aapt2CacheDir in aapt2CacheDirs) {
                val transformedDir = File(aapt2CacheDir, "transformed")
                val aapt2Bin = File(transformedDir, "aapt2")
                if (aapt2Bin.exists()) {
                    if (aapt2Bin.canExecute()) {
                        println("aapt2 already executable at ${aapt2Bin.absolutePath}")
                    } else {
                        aapt2Bin.setExecutable(true)
                        println("Made aapt2 executable at ${aapt2Bin.absolutePath}")
                    }
                    
                    // Also try to replace with system ARM64 version
                    if (aapt2Bin.length() != systemAapt2.length()) {
                        aapt2Bin.delete()
                        systemAapt2.copyTo(aapt2Bin)
                        aapt2Bin.setExecutable(true)
                        println("Replaced aapt2 with ARM64 version at ${aapt2Bin.absolutePath}")
                    }
                }
            }
        }
    }
}

// Add dependency on replaceAapt2 for resource processing tasks after project evaluation
afterEvaluate {
    tasks.named("processDebugResources").configure { dependsOn("replaceAapt2") }
    tasks.named("processReleaseResources").configure { dependsOn("replaceAapt2") }
}

fun getApiKey(): String {
    val props = Properties()
    File("local.properties").inputStream().use { props.load(it) }
    return props.getProperty("ANGEL_API_KEY", "")
}

fun getClientId(): String {
    val props = Properties()
    File("local.properties").inputStream().use { props.load(it) }
    return props.getProperty("ANGEL_CLIENT_ID", "")
}

fun getPassword(): String {
    val props = Properties()
    File("local.properties").inputStream().use { props.load(it) }
    return props.getProperty("ANGEL_PASSWORD", "")
}

fun getTotpSecret(): String {
    val props = Properties()
    File("local.properties").inputStream().use { props.load(it) }
    return props.getProperty("ANGEL_TOTP_SECRET", "")
}

dependencies {
    // Core Android & Compose
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.constraintlayout:constraintlayout-compose:1.0.1")

    // Hilt DI
    implementation("com.google.dagger:hilt-android:2.48")
    kapt("com.google.dagger:hilt-compiler:2.48")

    // Coroutines & Flow
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // JSON
    implementation("com.google.code.gson:gson:2.10.1")

    // Network - Retrofit & OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Room Database
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    // ViewModel & Navigation
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.6")

    // Coil for image loading (if needed)
    implementation("io.coil-kt:coil-compose:2.5.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.02.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}// compose compiler fix for kotlin 1.9.20
