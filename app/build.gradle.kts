import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "cr.glp.estaciones"
    compileSdk = 36

    defaultConfig {
        applicationId = "cr.glp.estaciones"
        minSdk = 24
        // targetSdk 36 = Android 16. Google Play exige subir esto cada año.
        targetSdk = 36
        versionCode = 10
        versionName = "1.2.1-experimento"
    }

    // Firma de release: solo si existe keystore.properties en la raíz del proyecto.
    // Si no existe, el APK de release sale SIN firmar (y no se puede instalar).
    // Ver README.md → "Firmar el APK para repartirlo".
    val archivoClaves = rootProject.file("keystore.properties")
    val claves = Properties().apply {
        if (archivoClaves.exists()) {
            archivoClaves.inputStream().use { load(it) }
        }
    }

    signingConfigs {
        if (archivoClaves.exists()) {
            create("release") {
                // Ojo: dentro del módulo `app`, file(...) resuelve relativo a app/.
                // Se usa rootProject.file(...) para que la ruta de keystore.properties
                // sea relativa a la raíz del proyecto, que es lo intuitivo.
                storeFile = rootProject.file(claves.getProperty("storeFile"))
                storePassword = claves.getProperty("storePassword")
                keyAlias = claves.getProperty("keyAlias")
                keyPassword = claves.getProperty("keyPassword")
            }
        }

        // Keystore de debug propio.
        // Motivo: en algunos entornos ~/.android no es escribible y Gradle no puede
        // generar el debug.keystore automático, lo que rompe la firma del APK.
        val localDebugKeystore = rootProject.file("debug.keystore")
        if (localDebugKeystore.exists()) {
            getByName("debug") {
                storeFile = localDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
        release {
            // Sin R8 a propósito: osmdroid y kotlinx-serialization dependen de reflexión
            // y el APK pesa apenas unos MB. Preferimos que no se rompa en el teléfono.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (archivoClaves.exists()) {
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    // Que un warning de lint no bloquee la compilación del APK.
    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // AndroidX base
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Compose + Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // JSON
    implementation(libs.kotlinx.serialization.json)

    // Corrutinas
    implementation(libs.kotlinx.coroutines.android)

    // Mapa
    implementation(libs.osmdroid.android)

    // Ubicación
    implementation(libs.play.services.location)

    // Pruebas JVM
    testImplementation(libs.junit)
}
