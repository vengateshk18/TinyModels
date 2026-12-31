import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// ---------------------------------------------------------------------------
// Release signing
//
// CI provides the keystore through RELEASE_* environment variables (see
// .github/workflows/release.yml). Local builds may instead put the same keys
// in the untracked release.properties file. When none are present the release
// build is unsigned, so debug work keeps working without a keystore.
// ---------------------------------------------------------------------------
val releaseProperties = Properties().apply {
    val file = rootProject.file("release.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun releaseValue(key: String): String? =
    (project.findProperty(key) as String?)?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(key).orNull?.takeIf { it.isNotBlank() }
        ?: releaseProperties.getProperty(key)?.takeIf { it.isNotBlank() }

val releaseStorePath = releaseValue("RELEASE_KEYSTORE_PATH")
val releaseStoreFile = releaseStorePath?.let { rootProject.file(it) }
val releaseStorePassword = releaseValue("RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = releaseValue("RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseValue("RELEASE_KEY_PASSWORD")

// A partial configuration must fail loudly rather than silently producing an
// unsigned bundle that Play rejects.
val releaseSigningValues = listOf(
    releaseStorePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
)
val releaseSigningConfigured = releaseSigningValues.all { it != null }

// Passwords are the signal that signing was actually requested. A local
// release.properties that only pins the path/alias must not break debug
// builds, but exporting one password without the rest is a real mistake.
val releaseSigningAttempted = releaseStorePassword != null || releaseKeyPassword != null
if (releaseSigningAttempted && !releaseSigningConfigured) {
    throw GradleException(
        "Incomplete release signing configuration. Set all of " +
            "RELEASE_KEYSTORE_PATH, RELEASE_KEYSTORE_PASSWORD, RELEASE_KEY_ALIAS " +
            "and RELEASE_KEY_PASSWORD (environment variables or release.properties)."
    )
}
if (releaseSigningConfigured && releaseStoreFile?.exists() != true) {
    throw GradleException(
        "Release keystore not found at ${releaseStoreFile?.absolutePath ?: "(null)"}"
    )
}

val versionNameOverride = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }

// Image Studio ships in releases. Pass -PimageStudioRelease=false to build one without it.
val imageStudioRelease = providers.gradleProperty("imageStudioRelease")
    .orElse(providers.environmentVariable("IMAGE_STUDIO_RELEASE"))
    .map { it.trim().ifEmpty { "true" } }
    .orElse("true").get().toBooleanStrict()

// The three public Android client identifiers (not a service account or admin token), from a Gradle
// property, the environment (CI) or the untracked release.properties.
fun imageReportSetting(property: String, variable: String) =
    (providers.gradleProperty(property).orNull ?: releaseValue(variable)).orEmpty().trim()
val reportProjectId = imageReportSetting("imageReportFirebaseProjectId", "IMAGE_REPORT_FIREBASE_PROJECT_ID")
val reportAppId = imageReportSetting("imageReportFirebaseAppId", "IMAGE_REPORT_FIREBASE_APP_ID")
val reportApiKey = imageReportSetting("imageReportFirebaseApiKey", "IMAGE_REPORT_FIREBASE_API_KEY")
val reportSettingsValid = reportProjectId.matches(Regex("[a-z][a-z0-9-]{4,28}[a-z0-9]")) &&
    reportAppId.matches(Regex("1:[0-9]+:android:[a-fA-F0-9]+")) &&
    reportApiKey.matches(Regex("AIza[0-9A-Za-z_-]{35}"))

// Only a release needs them, so debug builds and CI work without.
val checkImageReportSettings = tasks.register("checkImageReportSettings") {
    val problem = if (imageStudioRelease && !reportSettingsValid) {
        "Image Studio cannot be released without its report button. Set valid IMAGE_REPORT_FIREBASE_PROJECT_ID, " +
            "IMAGE_REPORT_FIREBASE_APP_ID and IMAGE_REPORT_FIREBASE_API_KEY (repository variables on GitHub, or " +
            "release.properties locally), or build with -PimageStudioRelease=false."
    } else null
    doLast { if (problem != null) throw GradleException(problem) }
}
tasks.configureEach { if (name == "preReleaseBuild") dependsOn(checkImageReportSettings) }

android {
    namespace = "com.ai.tinymodels"
    ndkVersion = "28.2.13676358"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/imagegen/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    compileSdk {
        version = release(37)
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.ai.tinymodels"
        manifestPlaceholders["launcherLabel"] = "@string/app_name"
        minSdk = 29
        targetSdk = 37
        versionCode = 1_002_001
        versionName = versionNameOverride ?: "1.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["imageStudioEnabled"] = imageStudioRelease.toString()
        buildConfigField("boolean", "IMAGE_STUDIO_PREVIEW", imageStudioRelease.toString())
        buildConfigField("boolean", "IMAGE_HUB_BROWSE", imageStudioRelease.toString())
        buildConfigField("String", "AD_APPEARANCE", "\"ca-app-pub-1239652378853704/9080765042\"")
        buildConfigField("String", "AD_FONT", "\"ca-app-pub-1239652378853704/5011005590\"")
        buildConfigField("String", "AD_CHAT_BACKGROUND", "\"ca-app-pub-1239652378853704/1356890528\"")
        buildConfigField("String", "AD_CHAT_THINKING_DISPLAY", "\"ca-app-pub-1239652378853704/7586032194\"")
        buildConfigField("String", "AD_CHAT_WEB_SEARCH", "\"ca-app-pub-1239652378853704/8871193707\"")
        buildConfigField("String", "AD_CHAT_MODEL_PERFORMANCE", "\"ca-app-pub-1239652378853704/4556544174\"")
        buildConfigField("String", "AD_COLLECTION_DETAIL", "\"ca-app-pub-1239652378853704/1473191626\"")
        buildConfigField("String", "AD_COLLECTIONS_LIST", "\"ca-app-pub-1239652378853704/7383201261\"")
        // Reserved: no ad requests while generation is running.
        buildConfigField("String", "AD_IMAGE_GEN_ANIMATION", "\"ca-app-pub-1239652378853704/2941393377\"")
        buildConfigField("String", "AD_IMAGE_GALLERY_PREVIEW", "\"ca-app-pub-1239652378853704/2727283724\"")
        buildConfigField("String", "AD_IMAGE_GALLERY", "\"ca-app-pub-1239652378853704/3180553176\"")
        buildConfigField("String", "AD_IMAGE_MODEL_LIST", "\"ca-app-pub-1239652378853704/4423508778\"")
        buildConfigField("String", "AD_IMAGE_PROMPT", "\"ca-app-pub-1239652378853704/9745961525\"")
        buildConfigField("String", "AD_IMAGE_RESULT", "\"ca-app-pub-1239652378853704/1605773746\"")
        buildConfigField("String", "AD_SERVER_DETAIL", "\"ca-app-pub-1239652378853704/1222630368\"")
        buildConfigField("String", "AD_MODEL_DETAIL", "\"ca-app-pub-1239652378853704/2344641350\"")
        buildConfigField("String", "AD_DOWNLOADED_MODEL", "\"ca-app-pub-1239652378853704/8718478017\"")
        buildConfigField("String", "AD_GAME_SETUP", "\"ca-app-pub-1239652378853704/2347289592\"")
        buildConfigField("String", "AD_PAPER_1", "\"ca-app-pub-1239652378853704/3713563347\"")
        buildConfigField("String", "AD_PAPER_2", "\"ca-app-pub-1239652378853704/1570936537\"")
        buildConfigField("String", "AD_BLOG_1", "\"ca-app-pub-1239652378853704/1769926283\"")
        buildConfigField("String", "AD_BLOG_2", "\"ca-app-pub-1239652378853704/4835073328\"")
        buildConfigField("String", "AD_CHAT_BANNER", "\"ca-app-pub-1239652378853704/6631691521\"")
        buildConfigField("String", "AD_GAME_END", "\"ca-app-pub-1239652378853704/9895828317\"")
        buildConfigField("String", "AD_SERVER_START", "\"ca-app-pub-1239652378853704/6881656316\"")
        buildConfigField("String", "AD_GAME_HINT", "\"ca-app-pub-1239652378853704/7269664974\"")
        buildConfigField("String", "AD_BENCHMARK_INFO", "\"ca-app-pub-1239652378853704/5309484534\"")
        buildConfigField("String", "AD_BENCHMARK_RESULT", "\"ca-app-pub-1239652378853704/4141687180\"")
        buildConfigField("String", "AD_BENCHMARK_RUNNING", "\"ca-app-pub-1239652378853704/6594646048\"")
        buildConfigField("String", "AD_BLOGS_LIST", "\"ca-app-pub-1239652378853704/9799393886\"")
        buildConfigField("String", "AD_DEVICE_INFO", "\"ca-app-pub-1239652378853704/2309730763\"")
        buildConfigField("String", "AD_DOWNLOADED_MODELS_LIST", "\"ca-app-pub-1239652378853704/1266618540\"")
        buildConfigField("String", "AD_HOME", "\"ca-app-pub-1239652378853704/6239422822\"")
        buildConfigField("String", "AD_MODELS_LIST", "\"ca-app-pub-1239652378853704/1015016301\"")
        buildConfigField("String", "AD_PAPERS_LIST", "\"ca-app-pub-1239652378853704/1206587998\"")
        buildConfigField("String", "AD_STORAGE", "\"ca-app-pub-1239652378853704/6598836279\"")
        buildConfigField("String", "AD_DOWNLOADED_IMAGE_MODEL", "\"ca-app-pub-1239652378853704/4970303680\"")
        buildConfigField("String", "AD_IMAGE_MODEL_DETAIL", "\"ca-app-pub-1239652378853704/6651415975\"")
        buildConfigField("String", "AD_TOOLS", "\"ca-app-pub-1239652378853704/6621973309\"")
        buildConfigField("String", "AD_CHAT_LIST", "\"ca-app-pub-1239652378853704/1761131508\"")
        buildConfigField("String", "AD_GAMES_LIST", "\"ca-app-pub-1239652378853704/2359897304\"")
        buildConfigField("String", "AD_SERVER_GUIDE", "\"ca-app-pub-1239652378853704/3993552331\"")
        buildConfigField("String", "AD_IMAGE_BENCHMARK", "\"ca-app-pub-1239652378853704/3475190936\"")
        buildConfigField("String", "AD_BENCHMARK_EXIT", "\"ca-app-pub-1239652378853704/9116877341\"")
        buildConfigField("String", "AD_IMAGE_EXIT", "\"ca-app-pub-1239652378853704/7803795673\"")
        buildConfigField("String", "AD_BEST_MOVE", "\"ca-app-pub-1239652378853704/8535945924\"")
        buildConfigField("String", "AD_CHAT_BACKGROUND_REWARD", "\"ca-app-pub-1239652378853704/6428143989\"")
        buildConfigField("String", "AD_TINY", "\"ca-app-pub-1239652378853704/9607023434\"")
        buildConfigField("String", "AD_LANGUAGE", "\"ca-app-pub-1239652378853704/2037177681\"")
        buildConfigField("String", "AD_DOCUMENTS", "\"ca-app-pub-1239652378853704/4124284972\"")
        buildConfigField("String", "AD_DEV_NOTES", "\"ca-app-pub-1239652378853704/1146079484\"")
        buildConfigField("String", "AD_GAME_ACTIVITY", "\"ca-app-pub-1239652378853704/8027870960\"")
        buildConfigField("String", "AD_MANAGE_MODELS", "\"ca-app-pub-1239652378853704/7101802101\"")
        buildConfigField("String", "AD_ESSENTIAL_MODEL", "\"ca-app-pub-1239652378853704/3987865248\"")
        buildConfigField("String", "AD_READING_EXIT", "\"ca-app-pub-1239652378853704/4088625955\"")
        buildConfigField("String", "AD_DAILY_EXIT", "\"ca-app-pub-1239652378853704/3932024922\"")
        buildConfigField("String", "AD_TINY_REWARD", "\"ca-app-pub-1239652378853704/9048620236\"")

        // Ship only the languages we actually translate (English default +
        // Spanish, Tamil, Hindi, French, Japanese, German and Russian). Keeps
        // the APK small and stops Android from offering a language the app has
        // no strings for. Must stay in sync with res/xml/locales_config.xml
        // and the AppLanguage enum.
        resourceConfigurations += listOf("en", "es", "ta", "hi", "fr", "ja", "de", "ru")

        // Real phones are arm64; shipping x86/x86_64/armeabi-v7a doubles the
        // native-lib size (LiteRT-LM's .so is ~22MB per ABI). Emulators can
        // still run the app via arm64 translation.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
                targets += "tinysd"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["launcherLabel"] = "@string/debug_launcher_name"
            manifestPlaceholders["imageStudioEnabled"] = "true"
            buildConfigField("boolean", "IMAGE_STUDIO_PREVIEW", "true")
            buildConfigField("boolean", "IMAGE_HUB_BROWSE", "true")
            buildConfigField("String", "AD_APPEARANCE", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_FONT", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_BACKGROUND", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_THINKING_DISPLAY", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_WEB_SEARCH", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_MODEL_PERFORMANCE", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_COLLECTION_DETAIL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_COLLECTIONS_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            // Reserved: no ad requests while generation is running.
            buildConfigField("String", "AD_IMAGE_GEN_ANIMATION", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_GALLERY_PREVIEW", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_GALLERY", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_MODEL_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_PROMPT", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_RESULT", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_SERVER_DETAIL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_MODEL_DETAIL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DOWNLOADED_MODEL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_GAME_SETUP", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_PAPER_1", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_PAPER_2", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BLOG_1", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BLOG_2", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_BANNER", "\"ca-app-pub-3940256099942544/9214589741\"")
            buildConfigField("String", "AD_GAME_END", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_SERVER_START", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_GAME_HINT", "\"ca-app-pub-3940256099942544/5224354917\"")
            buildConfigField("String", "AD_BENCHMARK_INFO", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BENCHMARK_RESULT", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BENCHMARK_RUNNING", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BLOGS_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DEVICE_INFO", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DOWNLOADED_MODELS_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_HOME", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_MODELS_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_PAPERS_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_STORAGE", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DOWNLOADED_IMAGE_MODEL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_MODEL_DETAIL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_TOOLS", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_CHAT_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_GAMES_LIST", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_SERVER_GUIDE", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_IMAGE_BENCHMARK", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_BENCHMARK_EXIT", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_IMAGE_EXIT", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_BEST_MOVE", "\"ca-app-pub-3940256099942544/5224354917\"")
            buildConfigField("String", "AD_CHAT_BACKGROUND_REWARD", "\"ca-app-pub-3940256099942544/5224354917\"")
            buildConfigField("String", "AD_TINY", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_LANGUAGE", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DOCUMENTS", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_DEV_NOTES", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_GAME_ACTIVITY", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_MANAGE_MODELS", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_ESSENTIAL_MODEL", "\"ca-app-pub-3940256099942544/2247696110\"")
            buildConfigField("String", "AD_READING_EXIT", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_DAILY_EXIT", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_TINY_REWARD", "\"ca-app-pub-3940256099942544/5224354917\"")
        }
        release {
            if (imageStudioRelease) {
                buildConfigField("String", "IMAGE_REPORT_FIREBASE_PROJECT_ID", "\"$reportProjectId\"")
                buildConfigField("String", "IMAGE_REPORT_FIREBASE_APP_ID", "\"$reportAppId\"")
                buildConfigField("String", "IMAGE_REPORT_FIREBASE_API_KEY", "\"$reportApiKey\"")
            }
            signingConfig = signingConfigs.findByName("release")
            // R8 shrinking: strips unused code/resources and compresses the
            // dex — the APK was ~61MB with optimization disabled.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // The app ships every translation in one APK and lets the user switch
    // language in-app (Settings → Appearance → Language). Play must therefore
    // NOT split the bundle per language, or the other translations would be
    // missing at runtime.
    bundle {
        language {
            enableSplit = false
        }
    }
    sourceSets {
        // The exact same versioned API guide and clients are served by GitHub Pages.
        getByName("main").assets.directories += "../docs/server-guide"
        getByName("debug") {
            kotlin.directories += "src/imageReportsEmailOnly/java"
            kotlin.directories += "src/imageStudio/java"
            assets.directories += "src/imageStudio/licenseAssets"
        }
        getByName("release") {
            if (imageStudioRelease) {
                kotlin.directories += "src/imageReportsFirestore/java"
                manifest.srcFile("src/imageReportsFirestore/AndroidManifest.xml")
                kotlin.directories += "src/imageStudio/java"
                assets.directories += "src/imageStudio/licenseAssets"
            } else {
                kotlin.directories += "src/imageReportsEmailOnly/java"
                kotlin.directories += "src/imageStudioDisabled/java"
            }
        }
    }
    androidResources {
        noCompress += "onnx"
    }
    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
    tasks.withType<Test> {
        jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED", "-Dnet.bytebuddy.experimental=true")
        // Opt-in live network eval: -PsearchEval=1
        systemProperty("searchEval", providers.gradleProperty("searchEval").getOrElse(""))
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        if (!imageStudioRelease) variant.packaging.jniLibs.excludes.add("**/libtinysd.so")
    }
}

dependencies {
    // Checks finished pictures and speaks with the natural voices.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    if (imageStudioRelease) {
        releaseImplementation(platform("com.google.firebase:firebase-bom:35.3.0"))
        releaseImplementation("com.google.firebase:firebase-auth")
        releaseImplementation("com.google.firebase:firebase-firestore")
        releaseImplementation("com.google.firebase:firebase-appcheck-playintegrity")
    }
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.airbnb.lottie.compose)
    implementation(libs.androidx.compose.ui)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.google.litertlm.android)

    // GGUF models: our own build of official llama.cpp.
    implementation(project(":llama-engine"))

    ksp(libs.androidx.room.compiler)

    // PDF text on phones whose Android cannot read it itself. BouncyCastle is only for files
    // locked with a certificate, which the app does not open.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") { exclude(group = "org.bouncycastle") }

    // Hilt (DI)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // DataStore (settings)
    implementation(libs.androidx.datastore.preferences)

    // Markdown rendering for chat bubbles
    implementation(libs.markdown.renderer)

    // Google Fonts (downloadable fonts for custom typography)
    implementation(libs.androidx.compose.ui.text.google.fonts)

    // Home screen widget
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.google.mobile.ads)
    implementation(libs.google.ads.consent)

    // Google Play In-App Review / Update
    implementation(libs.google.play.review)
    implementation(libs.google.play.review.ktx)
    implementation(libs.google.play.app.update)
    implementation(libs.google.play.app.update.ktx)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json)
    testImplementation(libs.mockk)
    // Runs the real migration SQL on the computer. The same version Room's compiler already uses.
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.androidx.core.testing)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
