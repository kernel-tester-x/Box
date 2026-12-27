import java.io.File
import java.util.Base64

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
}

android {
  namespace = "com.box.pureui"
  compileSdk = 37
  compileSdkMinor = 2
  ndkVersion = "27.2.12479018"

  defaultConfig {
    applicationId = "com.box.pureui"
    minSdk = 35
    targetSdk = 37
    versionCode = 202
    versionName = "2.0.0-pure.3"

    ndk {
      abiFilters += "arm64-v8a"
    }
  }

  signingConfigs {
    getByName("debug") {
      val b64File = rootProject.file("app/box-debug.keystore.b64")
      if (b64File.exists()) {
        val ksFile = layout.buildDirectory.file("box-debug.keystore").get().asFile
        ksFile.parentFile.mkdirs()
        ksFile.writeBytes(Base64.getMimeDecoder().decode(b64File.readText()))
        storeFile = ksFile
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName("debug")
    }
  }

  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
  }
}

dependencies {
  implementation(project(":smollm"))
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}

val buildPureUiRust =
  tasks.register<Exec>("buildPureUiRust") {
    workingDir = rootProject.file("../../engine/pure-ui")
    environment(
      "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS",
      "-C link-arg=-Wl,-z,max-page-size=16384",
    )
    val androidHome = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: ""
    if (androidHome.isNotEmpty()) {
      val ndkDir = "$androidHome/ndk/27.2.12479018"
      environment("ANDROID_NDK_HOME", ndkDir)
      environment("ANDROID_NDK_ROOT", ndkDir)
    }
    val jniOutDir = file("src/main/jniLibs")
    commandLine(
      "cargo",
      "ndk",
      "-t",
      "arm64-v8a",
      "--platform",
      "35",
      "-o",
      jniOutDir.absolutePath,
      "build",
      "--release",
      "--locked",
    )
    doLast {
      val engineSo = rootProject.file("app/src/main/jniLibs/arm64-v8a/libbox_engine.so")
      if (engineSo.exists()) {
        val dst = File(jniOutDir, "arm64-v8a/libbox_engine.so")
        dst.parentFile.mkdirs()
        engineSo.copyTo(dst, overwrite = true)
      }
    }
  }

tasks.matching { it.name == "preBuild" }.configureEach {
  dependsOn(buildPureUiRust)
}

tasks.matching { it.name == "assembleDebug" }.configureEach {
  doLast {
    val srcApk = layout.buildDirectory.file("outputs/apk/debug/pureui-debug.apk").get().asFile
    val dstApk = rootProject.file("app/build/outputs/apk/debug/app-debug.apk")
    dstApk.parentFile.mkdirs()
    srcApk.copyTo(dstApk, overwrite = true)
  }
}
