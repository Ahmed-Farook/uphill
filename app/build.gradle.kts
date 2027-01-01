plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Uphill Test: an app of its own beside Uphill, which gets what's new first. tools/test-release.sh sends it out.
val testBuild = providers.gradleProperty("testBuild").getOrElse("0").toInt()
val testNotes = providers.fileContents(layout.projectDirectory.file("test-notes.txt")).asText.getOrElse("").trim()

android {
    namespace = "com.uphill.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.uphill.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 30
        // -PappVersion=1.0.0 builds an "old" app, to see the update banner.
        versionName = providers.gradleProperty("appVersion").getOrElse("1.18.3")
        // -PupdateFeed=http://10.0.2.2:8000/update.json installs updates from there, to test that. Never set for a release.
        val feed = providers.gradleProperty("updateFeed").getOrElse("")
        buildConfigField("String", "UPDATE_FEED", "\"$feed\"")
        // -PgoogleTest=http://10.0.2.2:8000 syncs with a stand-in for Google there. Never set for a release.
        val google = providers.gradleProperty("googleTest").getOrElse("")
        buildConfigField("String", "GOOGLE_TEST", "\"$google\"")
        // Google knows this app by its signature; the id only tells that syncing has been set up there.
        val googleId = providers.gradleProperty("googleClientId").orElse(providers.environmentVariable("UPHILL_GOOGLE_ID")).getOrElse("")
        buildConfigField("boolean", "SYNC", "${googleId.isNotEmpty()}")
        buildConfigField("String", "TEST_NOTES", "\"\"")
        // Blocking apps while focusing: in Uphill Test only for now, see src/preview/AndroidManifest.xml.
        buildConfigField("boolean", "BLOCKING", "false")
        manifestPlaceholders["openFeed"] = feed.startsWith("http:") || google.startsWith("http:")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Only the first of two signatures: tools/sign-android.sh adds Uphill's own key to what is released after 1.13.
            signingConfig = signingConfigs.getByName("debug")
        }
        // Built like a release, so that what is tested is what comes out. Its name and icon are in src/preview.
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".test"
            versionNameSuffix = ".$testBuild"
            buildConfigField("boolean", "BLOCKING", "true")
            if (!providers.gradleProperty("updateFeed").isPresent) {
                buildConfigField("String", "UPDATE_FEED", "\"https://github.com/Ahmed-Farook/uphill/releases/download/test/test.json\"")
            }
            buildConfigField("String", "TEST_NOTES", "\"${testNotes.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")}\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Code shared with the desktop app.
    sourceSets["main"].kotlin.directories.add("../shared/src")

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Every test build must count as newer than the last, for Android too.
androidComponents.onVariants(androidComponents.selector().withBuildType("preview")) { variant ->
    variant.outputs.forEach { it.versionCode.set(it.versionCode.get() * 1000 + testBuild) }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.play.auth)
    implementation(libs.work)
}
