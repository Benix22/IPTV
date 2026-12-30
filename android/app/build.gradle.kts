plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.benix22.parrilla"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.slrsoluciones.iptvme"
        minSdk = 22
        targetSdk = 36
        versionCode = 40
        versionName = "1.21.0"
    }

    // Clave fija para que las actualizaciones se instalen encima de la versión anterior.
    // Es una clave de uso personal, no sirve para publicar en tiendas.
    signingConfigs {
        create("fija") {
            storeFile = file("../parrilla.keystore")
            storePassword = "parrilla"
            keyAlias = "parrilla"
            keyPassword = "parrilla"
        }
        // Clave de las tiendas. No está en el repositorio: se pasa por variables de entorno.
        create("tienda") {
            System.getenv("IPTVME_KEYSTORE")?.let {
                storeFile = file(it)
                storePassword = System.getenv("IPTVME_PASSWORD")
                keyAlias = "iptvme"
                keyPassword = System.getenv("IPTVME_PASSWORD")
            }
        }
    }

    // La misma app en tres ediciones; solo cambia cómo se paga.
    flavorDimensions += "tienda"
    productFlavors {
        /** La de los enlaces de GitHub: sin pagos. */
        create("directo") {
            isDefault = true
            signingConfig = signingConfigs.getByName("fija")
        }
        /** Google Play. */
        create("play") {
            minSdk = 23 // lo pide la librería de pagos
            signingConfig = signingConfigs.getByName("tienda")
        }
        /** Amazon Appstore, para los Fire TV. */
        create("amazon") { signingConfig = signingConfigs.getByName("tienda") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
            signingConfig = signingConfigs.getByName("fija")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil:2.7.0")

    "playImplementation"("com.android.billingclient:billing:8.3.0")
    "amazonImplementation"("com.amazon.device:amazon-appstore-sdk:3.0.9")

    testImplementation("junit:junit:4.13.2")
}
