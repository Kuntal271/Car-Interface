plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Every API key the app uses, from the git-ignored .env at the repository root (template: .env.example) or the environment, compiled
// in as BuildConfig fields and read through config/ApiKeys.kt. Never committed. A missing key builds as "" and its feature says so.
// Anyone holding the APK can extract a built-in key: give each key a spending limit (docs/SECURITY.md).
val apiKeyNames = listOf("OPENROUTER_API_KEY")
val dotEnv: Map<String, String> = rootProject.file(".env").takeIf { it.isFile }?.readLines().orEmpty()
    .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && "=" in it }
    .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim().removeSurrounding("\"") }
fun cloudKey(name: String): String = (System.getenv(name)?.takeIf { it.isNotBlank() } ?: dotEnv[name].orEmpty()).filter { it.isLetterOrDigit() || it in "-_." }

// Night round S20: the build number is the minute of the commit (data/BuildStamp.kt says why), for the demo, Lite and release builds
// only, so debug and test builds stay cacheable. Without git (a source archive) the minute of the build itself, which also only rises.
val commitSeconds: Long = providers.exec { commandLine("git", "log", "-1", "--format=%ct"); isIgnoreExitValue = true }
    .standardOutput.asText.map { it.trim().toLongOrNull() ?: 0L }.getOrElse(0L).takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000)
val shortCommit: String = providers.exec { commandLine("git", "rev-parse", "--short", "HEAD"); isIgnoreExitValue = true }
    .standardOutput.asText.map { it.trim() }.getOrElse("").ifEmpty { "local" }
val buildNo: Int = (commitSeconds / 60).toInt().coerceAtLeast(2)

android {
    namespace = "dev.kuntal.cockpit"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.kuntal.cockpit"
        minSdk = 28
        targetSdk = 30          // revisit after M4: match the unit's real Android version
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("boolean", "CAR_DATA", "true")       // false: Cockpit Lite (Settings.carData)
        buildConfigField("String", "BUILD", "\"\"")             // "<build number> <commit>" in demo, Lite and release (below)
        apiKeyNames.forEach { buildConfigField("String", it, "\"${cloudKey(it)}\"") }
    }

    signingConfigs {
        // Release key: supplied through the environment, never stored in the repo (tools/release.sh, docs/SECURITY.md).
        // Without COCKPIT_KEYSTORE the release build falls back to the machine's debug key (a warning is printed by tools/release.sh).
        val keystore = System.getenv("COCKPIT_KEYSTORE")
        if (!keystore.isNullOrBlank()) create("cockpitRelease") {
            storeFile = file(keystore)
            storePassword = System.getenv("COCKPIT_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("COCKPIT_KEY_ALIAS")
            keyPassword = System.getenv("COCKPIT_KEY_PASSWORD") ?: System.getenv("COCKPIT_KEYSTORE_PASSWORD")
            enableV3Signing = true      // lets the key be rotated later without reinstalling (minSdk 28 = Android 9, which has v3)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("cockpitRelease") ?: signingConfigs.getByName("debug")   // debug key only when no release key is configured
            // The wake word's speech engine is ~10 MB per CPU type: ARM only (head units, phones). x86_64 is the emulator's: debug builds.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            manifestPlaceholders["homeCategory"] = "android.intent.category.HOME"
            manifestPlaceholders["appLabel"] = "Cockpit"
        }
        debug {
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }    // x86_64: the emulator
            manifestPlaceholders["homeCategory"] = "android.intent.category.HOME"
            manifestPlaceholders["appLabel"] = "Cockpit"
        }
        // A phone demo (./gradlew :app:assembleDemo): the release build under its own id and name, installed next to the phone's own
        // launcher without replacing it (no HOME), demo data and the simulator as on a fresh install, 64-bit ARM only. docs/INSTALL.md.
        create("demo") {
            initWith(getByName("release"))
            applicationIdSuffix = ".demo"
            versionNameSuffix = if (project.hasProperty("demoListener")) "-demo-media" else "-demo"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            ndk { abiFilters.clear(); abiFilters += (project.findProperty("demoAbi") as String? ?: "arm64-v8a") }     // -PdemoAbi=x86_64: emulator smoke test
            manifestPlaceholders["homeCategory"] = "android.intent.category.DEFAULT"
            manifestPlaceholders["appLabel"] = "Cockpit Demo"
        }
        // Cockpit Lite (./gradlew :app:assembleLite, ADR-0017): a second app beside Cockpit that reads nothing from the car: no OBD
        // adapter, no Canbox, no simulator. Speed, trips and drive score come from the GPS. By default for a phone (not a launcher,
        // 64-bit ARM); -PliteHome builds it for the head unit: a launcher, for both ARM types.
        create("lite") {
            initWith(getByName("release"))
            applicationIdSuffix = ".lite"
            versionNameSuffix = "-lite"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("boolean", "CAR_DATA", "false")
            val unit = project.hasProperty("liteHome")
            ndk { abiFilters.clear(); abiFilters += if (unit) listOf("arm64-v8a", "armeabi-v7a") else listOf("arm64-v8a") }
            manifestPlaceholders["homeCategory"] = "android.intent.category." + if (unit) "HOME" else "DEFAULT"
            manifestPlaceholders["appLabel"] = "Cockpit Lite"
        }
    }
    // -PdemoListener: the phone demo keeps the notification listener (src/demoListener), for a phone whose Play Protect is paused.
    if (project.hasProperty("demoListener")) sourceSets.getByName("demo").manifest.srcFile("src/demoListener/AndroidManifest.xml")

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true     // Robolectric tests run against the merged manifest and resources
        // The demo film (DemoFilm.kt) renders only when asked: ./gradlew :app:testDebugUnitTest --tests '*DemoFilm*' -PdemoFilm=out.mp4
        unitTests.all {
            // Every Robolectric class runs in one test JVM; with all the teams' suites the default 512 MB heap ran out part way through.
            it.maxHeapSize = "2g"
            it.systemProperty("cockpit.noCloudEars", "1")      // Meg hears online by default: no test may send sound to the service (BestEars.NO_CLOUD)
            // No test reaches the internet: on a machine with a real .env every reply spoken in a test was paid for from the owner's
            // credits. Only the live benches, asked for by name, may. Robolectric still fetches its Android jars.
            if (listOf("megBench", "megRecord").none { p -> project.hasProperty(p) }) {
                listOf("http", "https").forEach { s ->
                    it.systemProperty("$s.proxyHost", "127.0.0.1")
                    it.systemProperty("$s.proxyPort", "9")                       // nothing listens there: refused at once
                }
                it.systemProperty("http.nonProxyHosts", "localhost|127.*|[::1]|*.invalid|repo1.maven.org")     // .invalid never exists
                System.getProperty("https.proxyHost")?.let { h ->
                    it.systemProperty("robolectric.dependency.proxy.host", h)
                    it.systemProperty("robolectric.dependency.proxy.port", System.getProperty("https.proxyPort") ?: "443")
                }
            }
            it.systemProperty("demoFilm", project.findProperty("demoFilm")?.toString().orEmpty())
            project.findProperty("demoFilmSeconds")?.let { s -> it.systemProperty("demoFilm.seconds", s.toString()) }
            project.findProperty("demoFilmTrace")?.let { _ -> it.systemProperty("demoFilm.trace", "1") }
            project.findProperty("perfProbe")?.let { p -> it.systemProperty("perfProbe", p.toString()) }
            project.findProperty("perfProbeScreens")?.let { p -> it.systemProperty("perfProbe.screens", p.toString()) }
            project.findProperty("perfProbeJfr")?.let { f -> it.jvmArgs("-XX:StartFlightRecording=filename=$f,settings=profile") }
            project.findProperty("phoneShot")?.let { d -> it.systemProperty("phoneShot", d.toString()) }
            project.findProperty("phoneShotPic")?.let { d -> it.systemProperty("phoneShotPic", d.toString()) }
            project.findProperty("phoneShotScreens")?.let { d -> it.systemProperty("phoneShotScreens", d.toString()) }
            project.findProperty("phoneShotTheme")?.let { d -> it.systemProperty("phoneShotTheme", d.toString()) }
            project.findProperty("megBench")?.let { d -> it.systemProperty("megBench", d.toString()) }       // MegBenchTest: live chat benchmark
            project.findProperty("megBenchEffort")?.let { e -> it.systemProperty("megBench.effort", e.toString()) }
            project.findProperty("megBenchModel")?.let { m -> it.systemProperty("megBench.model", m.toString()) }  // the benches only: another model (backlog 15)
            project.findProperty("megRecord")?.let { d -> it.systemProperty("megRecord", project.file(d.toString()).absolutePath) }  // MegChatRecordTest: records chat fixtures
            project.findProperty("engineWav")?.let { d -> it.systemProperty("engineWav", d.toString()) }      // EngineSoundSamples: one WAV per style
            // The monkey (MonkeyTest.kt): a short run is always on; -Pmonkey=<events per screen> makes it long, -PmonkeySeed=<n> picks other seeds.
            project.findProperty("monkey")?.let { n -> it.systemProperty("monkey", n.toString()) }
            project.findProperty("monkeySeed")?.let { n -> it.systemProperty("monkey.seed", n.toString()) }
            project.findProperty("monkeyRss")?.let { _ -> it.systemProperty("monkey.rss", "1") }
            project.findProperty("monkeyShots")?.let { d -> it.systemProperty("monkey.shots", d.toString()) }
        }
    }
    lint {
        // Play Store rule; this app is sideloaded onto an Android 11 head unit, and targetSdk 30 is deliberate (see targetSdk above).
        disable += "ExpiredTargetSdkVersion"
    }
}

kotlin { jvmToolchain(17) }

// Compose compiler reports (unstable classes, non-skippable composables): `tools/gb.sh -PcomposeReports=true :app:assembleRelease`,
// output in app/build/compose_compiler/. Off by default so normal builds are unchanged.
if (providers.gradleProperty("composeReports").isPresent) {
    composeCompiler {
        reportsDestination = layout.buildDirectory.dir("compose_compiler")
        metricsDestination = layout.buildDirectory.dir("compose_compiler")
    }
}

androidComponents {
    onVariants { v ->
        if (v.buildType == "debug") return@onVariants
        v.outputs.forEach { o ->
            o.versionCode.set(buildNo)
            val base = o.versionName.orNull.orEmpty()
            o.versionName.set("$base+$buildNo.$shortCommit")
        }
        v.buildConfigFields?.put("BUILD", com.android.build.api.variant.BuildConfigField("String", "\"$buildNo $shortCommit\"", "build number and commit"))
    }
}

dependencies {
    implementation(project(":vehicle"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    // Meg's on-device wake word ("Hey Meg"): Vosk small model, downloaded at first run (docs/VOICE.md 3.2). JNA comes as an AAR.
    implementation(libs.vosk.android)
    implementation(libs.jna) { artifact { type = "aar" } }
    // The split screen's map: MapLibre Native (open source, BSD) drawing OpenFreeMap's vector tiles, no key or account. The OpenGL ES
    // build rather than the default Vulkan one: head units ship old, weak GPUs whose Vulkan drivers are the least tested. 13.0.x is the
    // newest line built on the Kotlin 2.0 standard library; later ones pull in 2.2, a step for the whole app (and its compiler) first.
    implementation("org.maplibre.gl:android-sdk-opengl:13.0.2")
    // MapLibre's own HTTP client (it brings this version): kept-area downloads must carry Cockpit's User-Agent (OpenFreeMap's rule)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Robolectric: Android-side tests that still run as plain JVM unit tests (:app:testDebugUnitTest), no emulator.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    debugImplementation(libs.compose.ui.test.manifest)      // declares the bare ComponentActivity the Robolectric tests host composables in
}
