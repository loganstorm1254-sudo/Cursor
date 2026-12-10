plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

import java.net.URI
import java.util.zip.ZipInputStream

android {
    namespace = "com.isaaceyes.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.isaaceyes.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val voskModelDir = layout.projectDirectory.dir("src/main/assets/model-en-us")
val downloadVoskModel by tasks.registering {
    description = "Download offline English Vosk model into assets"
    outputs.dir(voskModelDir)
    doLast {
        val dest = voskModelDir.asFile
        val marker = File(dest, "am/final.mdl")
        if (marker.exists()) {
            logger.lifecycle("Vosk model already present")
            return@doLast
        }
        dest.mkdirs()
        val url = URI("https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip").toURL()
        logger.lifecycle("Downloading Vosk model…")
        val tmpZip = File(dest.parentFile, "vosk-model.zip")
        url.openStream().use { input ->
            tmpZip.outputStream().use { output -> input.copyTo(output) }
        }
        val unpackRoot = dest.parentFile
        ZipInputStream(tmpZip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(unpackRoot, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val extracted = File(unpackRoot, "vosk-model-small-en-us-0.15")
        if (extracted.exists()) {
            if (dest.exists()) dest.deleteRecursively()
            extracted.renameTo(dest)
        }
        tmpZip.delete()
        require(File(dest, "am/final.mdl").exists()) { "Vosk model unpack failed" }
    }
}

tasks.named("preBuild").configure {
    dependsOn(downloadVoskModel)
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
