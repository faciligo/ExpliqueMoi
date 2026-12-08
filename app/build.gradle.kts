plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "org.famille.expliquemoi"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.famille.expliquemoi"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "0.24-texte-du-jour"
    }

    // Clé fixe : le conteneur de compilation est éphémère, donc le debug.keystore
    // généré par Gradle changeait à chaque build et Android refusait la mise à jour
    // sur place. Clé locale pour une appli jamais publiée, à ne pas diffuser.
    signingConfigs {
        getByName("debug") {
            storeFile = file("../keystore/expliquemoi.jks")
            storePassword = "expliquemoi"
            keyAlias = "expliquemoi"
            keyPassword = "expliquemoi"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES",
                "META-INF/INDEX.LIST",
                "META-INF/versions/9/module-info.class",
                "META-INF/*.kotlin_module",
            )
        }
    }
}

dependencies {
    // Pas de SDK Anthropic : sa génération de schéma utilise une API de réflexion
    // absente d'Android (Method.getAnnotatedReturnType). L'API Messages est appelée
    // en HTTP direct avec OkHttp et org.json (fourni par Android).

    // Réseau + HTML jw.org
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.1")

    // Android
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Cache local
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Clé API chiffrée
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
