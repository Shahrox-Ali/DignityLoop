import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release signing values live in keystore.properties (not committed to Git).
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

// TiDB Cloud credentials live in tidb.properties (not committed to Git).
val tidbProps = Properties().apply {
    val f = rootProject.file("tidb.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun tidb(key: String, default: String = "") =
    "\"" + tidbProps.getProperty(key, default).replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.myapplication"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dignityloop.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "TIDB_HOST", tidb("host"))
        buildConfigField("int", "TIDB_PORT", tidbProps.getProperty("port", "4000"))
        buildConfigField("String", "TIDB_USER", tidb("user"))
        buildConfigField("String", "TIDB_PASSWORD", tidb("password"))
        buildConfigField("String", "TIDB_DATABASE", tidb("database", "dignityloop"))
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation(libs.recyclerview)
    implementation(libs.exifinterface)
    // MySQL protocol driver for TiDB. 5.1.x is the line that runs on Android's Java runtime.
    implementation(libs.mysql.connector)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
