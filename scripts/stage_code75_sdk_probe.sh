#!/usr/bin/env bash
# Isolated test of the official client/model/sample, not a learner APK.
set -euo pipefail
out="${1:?scratch project directory required}"
root="$(cd "$(dirname "$0")/.." && pwd)"
mkdir -p "$out/src/main" "$out/src/androidTest/kotlin/com/quransafeguard/hifz/preview" "$out/src/main/java/com/quransafeguard/hifz/preview" "$out/src/test/java/com/quransafeguard/hifz/preview"
cat > "$out/settings.gradle.kts" <<'EOF'
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "HaafidhV4SdkProbe"
EOF
cat > "$out/build.gradle.kts" <<'EOF'
plugins { id("com.android.application") version "9.3.0" }
val key = providers.environmentVariable("QURANLAB_KEY").orNull ?: ""
check(key.matches(Regex("qlk_v1_[A-Za-z0-9_-]+"))) { "QURANLAB_KEY missing or invalid" }
android {
    namespace = "com.quransafeguard.hifz.preview"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.quransafeguard.hifz.tajweedformer75"
        minSdk = 26
        targetSdk = 36
        versionCode = 74
        versionName = "2.1.0-SDK-PROBE-NOT-DELIVERY"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "TAJWEEDFORMER_ENABLED", "true")
        buildConfigField("String", "QURANLAB_KEY", "\"$key\"")
    }
    buildFeatures { buildConfig = true }
}
dependencies {
    implementation("ai.quranlab:tajweedformer:4.1.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
EOF
printf '%s\n' 'android.useAndroidX=true' 'org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8' > "$out/gradle.properties"
cat > "$out/src/main/AndroidManifest.xml" <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="Haafidh V4 SDK probe — not delivery" android:allowBackup="false" android:supportsRtl="true" />
</manifest>
EOF
cp "$root/hifz-app/src/tajweedformerAndroidTest/kotlin/com/quransafeguard/hifz/preview/TajweedFormerSdkActivationTest.kt" "$out/src/androidTest/kotlin/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedCtcReference.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedCtcReferenceTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedCorrectionSensitivity.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedCorrectionSensitivityTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
mkdir -p "$out/src/main/kotlin/com/quransafeguard/hifz/preview"
cp "$root/hifz-app/src/tajweedformer/kotlin/com/quransafeguard/hifz/preview/TajweedPcmSession.kt" "$out/src/main/kotlin/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedSettledWords.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedSettledWordsTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/tajweedformer/kotlin/com/quransafeguard/hifz/preview/TajweedReferenceAnchors.kt" "$out/src/main/kotlin/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedExactWordLocation.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedExactWordLocationTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/tajweedformer/kotlin/com/quransafeguard/hifz/preview/TajweedCaptureBridge.kt" "$out/src/main/kotlin/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/VoiceInference.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedCtcWindow.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedOfficialSites.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/main/java/com/quransafeguard/hifz/preview/TajweedOfficialSiteCheck.java" "$out/src/main/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedCtcWindowTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
cp "$root/hifz-app/src/test/java/com/quransafeguard/hifz/preview/TajweedVendorVectorTest.java" "$out/src/test/java/com/quransafeguard/hifz/preview/"
