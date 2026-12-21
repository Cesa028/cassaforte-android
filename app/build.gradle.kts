import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Il keystore di firma NON sta nel repo: cartella utente (o variabile CASSAFORTE_KEYSTORE_PROPS).
val ksProps = Properties().apply {
    val f = file(System.getenv("CASSAFORTE_KEYSTORE_PROPS") ?: "${System.getProperty("user.home")}/.cassaforte-android/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "it.cesa028.cassaforte"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.cesa028.cassaforte"
        minSdk = 26
        targetSdk = 35
        versionCode = 10401
        versionName = "1.4.1"
    }

    signingConfigs {
        if (ksProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(ksProps.getProperty("storeFile"))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "Cassaforte PROVA"
            buildConfigField("boolean", "SCREENSHOTS_ALLOWED", "true")   // solo per le prove su emulatore
        }
        release {
            manifestPlaceholders["appLabel"] = "Cassaforte"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "SCREENSHOTS_ALLOWED", "false")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    lint { abortOnError = false }
    sourceSets["main"].assets.srcDirs("src/main/assets", "../licenses")
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.guava:listenablefuture:1.0")   // solo l interfaccia, per lo stato di «app inutilizzata»
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
