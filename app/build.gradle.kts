import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Читаем секреты из local.properties (не коммитится в git)
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val apiToken: String = localProperties.getProperty("API_AUTH_TOKEN", "")
val apiBaseUrl: String = localProperties.getProperty("API_BASE_URL", "http://10.0.2.2:8000")

fun kotlinString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

// Release без сервера/токена собирался «успешно», но ни один запрос не проходил
// (http://10.0.2.2 и пустой токен). Теперь такая сборка падает сразу.
gradle.taskGraph.whenReady {
    if (allTasks.any { it.name.contains("Release") && it.project == project }) {
        require(apiBaseUrl.startsWith("https://")) {
            "API_BASE_URL в local.properties должен быть https://... для release (сейчас: $apiBaseUrl)"
        }
        require(apiToken.isNotBlank()) { "API_AUTH_TOKEN в local.properties пуст — release без токена не работает" }
    }
}

android {
    namespace = "com.colatracker"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.colatracker"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "2.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }

        // Секреты из local.properties → BuildConfig (экранированы для строкового литерала Kotlin)
        buildConfigField("String", "API_AUTH_TOKEN", kotlinString(apiToken))
        buildConfigField("String", "API_BASE_URL", kotlinString(apiBaseUrl))
    }

    // Подпись release-сборки: keystore и пароли лежат в local.properties (не в git).
    // Без них release собирается неподписанным — проект собирается и у тех, у кого ключа нет.
    signingConfigs {
        val storePath = localProperties.getProperty("RELEASE_STORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = localProperties.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = localProperties.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    
    kotlinOptions {
        jvmTarget = "1.8"
    }
    
    buildFeatures {
        compose = true
        buildConfig = true
    }
    
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
    
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Jetpack Compose
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    // navigation-compose не используется: навигация сделана вручную в MainActivity

    // ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    
    // Ktor Client
    implementation("io.ktor:ktor-client-core:2.3.7")
    implementation("io.ktor:ktor-client-cio:2.3.7")
    implementation("io.ktor:ktor-client-content-negotiation:2.3.7")
    implementation("io.ktor:ktor-serialization-kotlinx-json:2.3.7")
    implementation("io.ktor:ktor-client-logging:2.3.7")
    // ktor-client-auth не используется: токен ставится вручную в defaultRequest

    // Kotlinx Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")
    
    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    
    // Coil for image loading
    implementation("io.coil-kt:coil-compose:2.5.0")
    
    // Core
    implementation("androidx.core:core-ktx:1.12.0")

    // Ориентация фото с камеры (EXIF)
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    
    // Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Unit-тесты
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")

    // UI-тесты (connectedDebugAndroidTest, нужен эмулятор/устройство)
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.06.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
}
