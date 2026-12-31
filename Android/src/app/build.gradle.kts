/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import java.util.Base64

plugins {
  alias(libs.plugins.android.application)
  // Note: set apply to true to enable google-services (requires google-services.json).
  alias(libs.plugins.google.services) apply false
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.protobuf)
  alias(libs.plugins.hilt.application)
  alias(libs.plugins.oss.licenses)
  alias(libs.plugins.ksp)
}

android {
  namespace = "com.google.ai.edge.gallery"
  compileSdk = 37
  compileSdkMinor = 2

  defaultConfig {
    applicationId = "com.box.gallery"
    minSdk = 35
    targetSdk = 37
    versionCode = 192
    versionName = "1.8.0-test.17"

    // Needed for HuggingFace auth workflows.
    // Use the scheme of the "Redirect URLs" in HuggingFace app.
    manifestPlaceholders["appAuthRedirectScheme"] =
        "REPLACE_WITH_YOUR_REDIRECT_SCHEME_IN_HUGGINGFACE_APP"
    // No applicationName placeholder needed - AndroidManifest.xml directly references the class

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    ndk {
      abiFilters += "arm64-v8a"
    }
  }

  signingConfigs {
    getByName("debug") {
      val b64File = file("box-debug.keystore.b64")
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
      useLegacyPackaging = true
      // Strip ~125 MB of unused vendor NPU/DSP blobs (Hexagon HTP V69-V81, MediaTek, Tensor)
      // Box runs GGUF on Arm64 CPU+KleidiAI and LiteRT-LM on CPU/GPU.
      excludes += listOf(
        "**/libQnnHtp*.so",
        "**/libQnnSystem.so",
        "**/libLiteRtDispatch_Qualcomm.so",
        "**/libLiteRtDispatch_MediaTek.so",
        "**/libLiteRtDispatch_GoogleTensor.so",
      )
    }
    dex {
      useLegacyPackaging = true
    }
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    freeCompilerArgs.add("-Xcontext-parameters")
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.compose.navigation)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlin.reflect)
  implementation(libs.material.icon.extended)
  implementation(libs.androidx.work.runtime)
  implementation(libs.androidx.datastore)
  implementation(libs.com.google.code.gson)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.security.crypto)
  implementation(libs.androidx.webkit)
  implementation(libs.litertlm)
  implementation(libs.commonmark)
  implementation(libs.richtext)
  implementation(libs.tflite)
  implementation(libs.tflite.gpu)
  implementation(libs.tflite.support)
  implementation(libs.camerax.core)
  implementation(libs.camerax.camera2)
  implementation(libs.camerax.lifecycle)
  implementation(libs.camerax.view)
  implementation(libs.openid.appauth)
  implementation(libs.androidx.splashscreen)
  implementation(libs.protobuf.javalite)
  implementation(libs.hilt.android)
  implementation(libs.hilt.navigation.compose)
  implementation(libs.play.services.oss.licenses)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.analytics)
  implementation(libs.firebase.messaging)
  implementation(libs.androidx.exifinterface)
  implementation(libs.moshi.kotlin)

  // Box: Biometric authentication (StrongBox)
  implementation(libs.androidx.biometric)

  // Box: Encrypted Room database for chat persistence
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)
  implementation(libs.sqlcipher.android)
  implementation(libs.sqlite)

  // Box: llama.cpp native inference module for GGUF models
  implementation(project(":smollm"))

  // Box: stable-diffusion.cpp native inference for image generation
  implementation(project(":stablediffusion"))
  implementation(project(":whisper"))

  // Box: Material 3 adaptive navigation
  implementation(libs.androidx.material3.adaptive.navigation.suite)
  implementation(libs.androidx.material3.window.size)

  // Box: Rust/UniFFI JNA runtime + Artefact base stack (UI unchanged)
  implementation(libs.jna) { artifact { type = "aar" } }
  implementation(libs.kyant.shapes)
  implementation(libs.zxing.embedded)
  implementation(libs.zxing.core)

  ksp(libs.hilt.android.compiler)
  ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
  testImplementation(libs.junit)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  androidTestImplementation(libs.hilt.android.testing)
  debugImplementation(libs.androidx.ui.tooling)
  debugImplementation(libs.androidx.ui.test.manifest)
  ksp(libs.moshi.kotlin.codegen)
  implementation(libs.mlkit.genai.prompt)
  // Box v1.7.0: Real on-device AI Background Removal & Offline 59-Language Live Translator
  implementation(libs.mlkit.subject.segmentation)
  implementation(libs.mlkit.translate)
}

configurations.all {
  resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
}

protobuf {
  protoc { artifact = "com.google.protobuf:protoc:4.37.1" }
  generateProtoTasks { all().forEach { it.plugins { create("java") { option("lite") } } } }
}

// OSS Licenses plugin uses groovy.util.XmlSlurper which was moved to groovy-xml in Groovy 4.x
// (Gradle 9+). The plugin (0.10.6) hasn't been updated for this. Disable the broken task;
// the OssLicensesMenuActivity still compiles — it just won't have license data at runtime.
tasks.configureEach {
  if (name.endsWith("OssLicensesTask")) enabled = false
}
