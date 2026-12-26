import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

ktlint {
    android.set(true)
    version.set("1.8.0")
    ignoreFailures.set(false)
    filter {
        exclude { it.file.path.contains("/build/") }
        exclude { it.file.path.contains("/cpp/3rdparty/") }
    }
}

detekt {
    toolVersion = "1.23.7"
    config.setFrom("$projectDir/detekt.yml")
    buildUponDefaultConfig = true
    parallel = true
    baseline = file("$projectDir/detekt-baseline.xml")
    source.setFrom(files("src/main/java", "src/main/kotlin"))
}

android {
    namespace = "io.github.xororz.localdream"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.denius.localdreamcanvas"
        minSdk = 28
//        minSdk = 31
        targetSdk = 37
        // Fork versioning: versionCode = upstream code * 100 + canvas release,
        // so it always grows (also when upstream bumps its own code). The
        // in-app update check compares it with the number in the APK name.
        val upstreamVersionCode = 76
        val upstreamVersionName = "3.0.0-alpha.10"
        val canvasRelease = 18
        versionCode = upstreamVersionCode * 100 + canvasRelease
        versionName = "$upstreamVersionName-canvas.$canvasRelease"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file(project.findProperty("RELEASE_STORE_FILE") as String? ?: "keystore.jks")
            storePassword = project.findProperty("RELEASE_STORE_PASSWORD") as String?
            keyAlias = project.findProperty("RELEASE_KEY_ALIAS") as String?
            keyPassword = project.findProperty("RELEASE_KEY_PASSWORD") as String?
        }
    }

    bundle {
        density {
            enableSplit = true
        }
        abi {
            enableSplit = true
        }
        language {
            enableSplit = false
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            // Separate package: signed with the default debug key so it never
            // collides with (or needs the keystore of) the upstream app.
            applicationIdSuffix = ".debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
    flavorDimensions += "version"
    productFlavors {
        create("basic") {
            dimension = "version"
            versionNameSuffix = ""
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/**
 * Fork: the native libraries are gitignored, so an APK built from another
 * checkout can silently package upstream's copy, without our C++ changes (it
 * happened in canvas.15). Fails the packaging unless the core library carries
 * the fingerprint of the current C++ sources (see CMakeLists.txt) and the DiT
 * files, taken from the upstream release, match dit/prebuilt.sha256.
 */
abstract class CheckNativeLibs : DefaultTask() {
    @get:Internal
    abstract val mainDir: DirectoryProperty

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun sha256(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    // Same as CMakeLists.txt: SHA-256 of the "xx xx " hex dump with LF endings.
    private fun sourceHash(file: File): String {
        val text = file.readBytes().toString(Charsets.ISO_8859_1).replace("\r\n", "\n")
        val digits = "0123456789abcdef"
        val dump = StringBuilder(text.length * 3)
        text.forEach { dump.append(digits[it.code shr 4]).append(digits[it.code and 15]).append(' ') }
        return sha256(dump.toString().toByteArray())
    }

    @TaskAction
    fun check() {
        val main = mainDir.get().asFile
        val cpp = File(main, "cpp")
        val sources = listOf("src", "include").flatMap { dir -> File(cpp, dir).walkTopDown().filter { it.isFile } }
            .map { it.relativeTo(cpp).invariantSeparatorsPath } + listOf("CMakeLists.txt", "SampleApp.patch")
        val expected = sha256(sources.sorted().joinToString("") { "$it ${sourceHash(File(cpp, it))}\n" }.toByteArray())

        val core = File(main, "jniLibs/arm64-v8a/libstable_diffusion_core.so")
        if (!core.isFile) throw GradleException("Missing $core: build it from app/src/main/cpp.")
        val found = Regex("fork-native-src:([0-9a-f]{64})")
            .find(core.readBytes().toString(Charsets.ISO_8859_1))?.groupValues?.get(1)
        if (found != expected) {
            throw GradleException(
                "$core was not built from the current C++ sources " +
                    (if (found == null) "(no fingerprint: upstream's or an old copy)" else "(built from $found)") +
                    ", expected $expected. Rebuild it from app/src/main/cpp and copy it to jniLibs.",
            )
        }

        File(cpp, "dit/prebuilt.sha256").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val (sum, path) = line.trim().split(Regex("\\s+"), limit = 2)
            val file = File(main, path)
            if (!file.isFile || sha256(file.readBytes()) != sum) {
                throw GradleException(
                    "$file is missing or is not the version this source needs. Take it from the upstream APK " +
                        "named in dit/prebuilt.sha256, or build it (dit/build.sh) and update that file.",
                )
            }
        }
    }
}

val checkNativeLibs = tasks.register<CheckNativeLibs>("checkNativeLibs") {
    group = "verification"
    description = "Checks that the prebuilt native libraries match the sources."
    mainDir.set(layout.projectDirectory.dir("src/main"))
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(checkNativeLibs)
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val versionName = output.versionName.orNull
            val versionCode = output.versionCode.orNull
            if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                output.outputFileName.set("LocalDreamCanvas_armv8a_${versionName}_$versionCode.apk")
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material3.adaptive)
    implementation(libs.androidx.material3.window.size)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.okhttp)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.material3.xml)
    implementation(libs.coil.compose)
    implementation(libs.cropify)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    // Adds the ktlint-rule wrappers to detekt; we only enable UnusedImports
    // (the standalone ktlint plugin's no-unused-imports does not flag them).
    detektPlugins(libs.detekt.formatting)
}
