import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** BuildConfig field, Gradle property, production value. */
val urls = listOf(
    Triple("DRIVE_BASE_URL", "driveBaseUrl", "https://drive.vaultspec.me/drive-api"),
    Triple("MAIL_BASE_URL", "mailBaseUrl", "https://mail.vaultspec.me/mail-api"),
    Triple("CLOUD_BASE_URL", "cloudBaseUrl", "https://api.vaultspec.in"),
    Triple("WEB_URL", "webUrl", "https://drive.vaultspec.me"),
)

val localProperties: Properties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// VaultSpec accounts (version 2): the Rust core and its Kotlin client, from github.com/VaultSpec/vaultspec-account,
// the same release Pass uses. Pinned by version and SHA-256 and unpacked into .deps/. A local build can stand in
// for it with account.lib.dir in local.properties (vaultspec-account/ffi/dist/android/vaultspec-account).
val accountLibVersion = "0.1.2"
val accountLibSha256 = "8c3e38bf9323146ad039434091e0a006c0ae415e8c15dea54c48a4fc39556889"
val accountLib: File = localProperties.getProperty("account.lib.dir")?.let(::File)
    ?: rootProject.file(".deps/vaultspec-account-$accountLibVersion/vaultspec-account").also { dir ->
        if (dir.resolve("src/main/kotlin").isDirectory) return@also
        val url = "https://github.com/VaultSpec/vaultspec-account/releases/download/v$accountLibVersion/vaultspec-account-android.zip"
        val bytes = URI(url).toURL().openStream().use { it.readBytes() }
        val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(sum == accountLibSha256) { "vaultspec-account-android.zip $accountLibVersion: SHA-256 $sum, expected $accountLibSha256" }
        val root = dir.parentFile.canonicalFile
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val out = root.resolve(entry.name).canonicalFile
                check(out.path.startsWith(root.path + File.separator)) { "Unexpected path in the archive: ${entry.name}" }
                if (entry.isDirectory) out.mkdirs() else { out.parentFile.mkdirs(); out.writeBytes(zip.readBytes()) }
            }
        }
    }

// The Drive core (github.com/VaultSpec/drive-core): the file format, the Drive client and its Kotlin bindings,
// built by its build-android.sh. A sibling checkout is used by default; drive.core.dir in local.properties points
// elsewhere. (A pinned release download, like the account library's, comes with the first drive-core release.)
val driveCore: File = (localProperties.getProperty("drive.core.dir")?.let(::File)
    ?: rootProject.file("../vaultspec-drive-core/dist/android/vaultspec-drive-core")).also { dir ->
    check(dir.resolve("src/main/kotlin").isDirectory) { "Build the Drive core first: vaultspec-drive-core/build-android.sh (or set drive.core.dir)" }
}

android {
    namespace = "com.vaultspec.drive"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.vaultspec.drive"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"

        // Production by default. Override with -PdriveBaseUrl / -PmailBaseUrl / -PcloudBaseUrl, or in debug builds
        // with drive.base.url / mail.base.url / cloud.base.url in local.properties (emulator: http://10.0.2.2:…).
        for ((field, prop, fallback) in urls) {
            buildConfigField("String", field, "\"${(project.findProperty(prop) as String?) ?: fallback}\"")
        }
    }

    buildTypes {
        debug {
            for ((field, prop, fallback) in urls) {
                val local = localProperties.getProperty(prop.replace(Regex("([A-Z])"), ".$1").lowercase())
                buildConfigField("String", field, "\"${(project.findProperty(prop) as String?) ?: local ?: fallback}\"")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    sourceSets["main"].kotlin.directories.add(accountLib.resolve("src/main/kotlin").path)
    sourceSets["main"].jniLibs.directories.add(accountLib.resolve("src/main/jniLibs").path)
    sourceSets["main"].kotlin.directories.add(driveCore.resolve("src/main/kotlin").path)
    sourceSets["main"].jniLibs.directories.add(driveCore.resolve("src/main/jniLibs").path)

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // Fingerprint or face unlock, as in Pass
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Background uploads (photo backup) and transfers that outlive the screen
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // Image previews from decrypted files
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Hinge and posture on foldables
    implementation("androidx.window:window:1.3.0")
    // The account library's and the Drive core's bindings call Rust through JNA
    implementation("net.java.dev.jna:jna:5.17.0@aar")

    testImplementation("junit:junit:4.13.2")
}
