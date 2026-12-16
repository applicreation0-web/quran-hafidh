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

# Independent published recording of physical folio 1, for observation only.
# Keep the original continuous take. Do not construct it by joining ayah clips.
assets="$out/src/androidTest/assets"
mkdir -p "$assets"
sample="$out/fatiha-continuous.mp3"
curl -fsSL --retry 2 --max-time 40   https://download.quranicaudio.com/quran/mahmood_khaleel_al-husaree/001.mp3 -o "$sample"
printf '%s  %s\n' 2e20e7d8809d68ad305f81296a0d06e4464697609db629d7e5c7e957be176b08 "$sample" | sha256sum -c -
ffmpeg -v error -i "$sample" -vn -ac 1 -ar 16000 -f s16le "$assets/folio-1.pcm"
rm "$sample"
python3 - "$root" "$assets/folio-1.json" <<'PY_PAGE'
from collections import Counter
import json
from pathlib import Path
import sys

root = Path(sys.argv[1])
geometry = json.loads((root / "app/src/main/assets/reader109/geometry.json").read_text())
boxes = json.loads((root / "hifz-app/src/main/word-source/quran-ws-v1.1.2/word-boxes-001-150.json").read_text())
verses = list(dict.fromkeys(v for line in geometry["pages"]["1"]["lines"] for v in line["verses"]))
counts = Counter(box[0].rsplit(":", 1)[0] for box in boxes["pages"]["1"])
assert verses == [f"1:{number}" for number in range(1, 8)] and set(counts) == set(verses)
output = [{"surah": int(v.split(":")[0]), "ayah": int(v.split(":")[1]), "words": counts[v]} for v in verses]
Path(sys.argv[2]).write_text(json.dumps(output))
PY_PAGE

# Public Husary murattal recordings. The multi-ayah inputs concatenate actual
# individual verse recordings, not a natural continuous recording with wasl.
# Report source fingerprints, no audio/model published.
python3 - "$root" "$assets" <<'PY_EXCERPTS'
from collections import Counter
import hashlib
import json
from pathlib import Path
import subprocess
import sys
root, assets = map(Path, sys.argv[1:])
boxes = json.loads((root / "hifz-app/src/main/word-source/quran-ws-v1.1.2/word-boxes-001-150.json").read_text())
counts = Counter(box[0].rsplit(":", 1)[0] for page in boxes["pages"].values() for box in page)
cases = {"baqara_94_95": [(2,94),(2,95)], "baqara_282": [(2,282)], "nissa_1_2": [(4,1),(4,2)]}
for label, verses in cases.items():
    refs = []
    with (assets / (label+".pcm")).open("wb") as target:
        for s,a in verses:
            key=f"{s}:{a}"
            assert counts[key]>0, key
            refs.append({"surah":s,"ayah":a,"words":counts[key]})
            mp3=assets / "temporary-public-ayah.mp3"
            url=f"https://everyayah.com/data/Husary_128kbps/{s:03d}{a:03d}.mp3"
            subprocess.run(["curl","-fsSL","--retry","2","--max-time","60",url,"-o",str(mp3)],check=True)
            print("PUBLIC_AYAH",key,"sha256",hashlib.sha256(mp3.read_bytes()).hexdigest())
            pcm=subprocess.check_output(["ffmpeg","-v","error","-i",str(mp3),"-vn","-ac","1","-ar","16000","-f","s16le","pipe:1"])
            assert pcm and len(pcm)%2==0
            target.write(pcm)
            mp3.unlink()
    if label=="baqara_282": assert refs[0]["words"]==128
    (assets / (label+".json")).write_text(json.dumps(refs))
    print("PUBLIC_EXCERPT",label,"words",sum(v["words"] for v in refs),"audio_ms",(assets / (label+".pcm")).stat().st_size//32)
PY_EXCERPTS
