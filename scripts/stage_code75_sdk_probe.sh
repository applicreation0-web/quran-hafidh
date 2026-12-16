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

# Geometry coverage: audit every page's source, then replay selected public
# real audio. Surah recordings preserve their natural pauses; joined separate
# ayahs do not establish wasl. Neither proves Android page navigation.
assets="$out/src/androidTest/assets"
mkdir -p "$assets"
python3 - "$root" "$assets" <<'PY_GEOMETRY'
from collections import Counter, defaultdict
import hashlib, json, subprocess, sys
from pathlib import Path
root, assets=map(Path,sys.argv[1:])
g=json.loads((root/"app/src/main/assets/reader109/geometry.json").read_text())
assert len(g["pages"])==604 and len(g["verses"])==6236
assert all(len(p)==1 for p in g["verses"].values())
box_pages={}
for p in sorted((root/"hifz-app/src/main/word-source/quran-ws-v1.1.2").glob("word-boxes-*.json")):
    for key, boxes in json.loads(p.read_text())["pages"].items():
        assert key not in box_pages
        box_pages[key]=boxes
assert set(box_pages)==set(g["pages"])
counts={}
lines=Counter()
multi=0
for page, data in g["pages"].items():
    lines[len(data["lines"])]+=1
    keys=list(dict.fromkeys(v for l in data["lines"] for v in l["verses"]))
    words=defaultdict(list)
    for box in box_pages[page]:
        s,a,w=box[0].split(":")
        words[s+":"+a].append(int(w))
    assert set(keys)==set(words),page
    multi+=len({v.split(":")[0] for v in keys})>1
    for v in keys:
        assert g["verses"][v]==[int(page)],(page,v)
        assert sorted(words[v])==list(range(1,len(words[v])+1)),(page,v)
        counts[v]=len(words[v])
assert len(counts)==6236 and multi==54
(assets/"all-qcf-counts.json").write_text(json.dumps(counts))
source=root/"scripts/qcf-r011-opening-groups.json"
group_data=json.loads(source.read_text())
assert len(group_data["groups"])==30 and sum(n>1 for n in group_data["groups"].values())==27
(assets/"qcf-r011-opening-groups.json").write_text(json.dumps(group_data))
print("QCF_GEOMETRY_AUDIT",json.dumps({"pages":604,"verses":6236,"split_verses":0,"multi_surah_pages":multi,"line_counts":dict(lines),"words":sum(counts.values())},sort_keys=True))
def full_page(page):
    return [tuple(map(int,v.split(":"))) for v in dict.fromkeys(v for l in g["pages"][str(page)]["lines"] for v in l["verses"])]
# Reuse existing Fatiha (7 lines), Baqara 282 and Nissa cases in the other
# campaign; this job concentrates on complementary geometry and boundaries.
cases=[
 ("hijr_15_6_8",[(15,6),(15,7),(15,8)],"joined_real_ayah_audio",None),
 ("last_page604",full_page(604),"joined_natural_surah_audio",[112,113,114]),
 ("last_page604_ayah_clips",full_page(604),"joined_real_ayah_audio",None),
 ("nas_full_surah",[(114,a) for a in range(1,7)],"natural_full_surah_audio",[114]),
 ("nas_3_isolated",[(114,3)],"real_single_ayah_audio",None),
]
manifest=[]
for name,vs,origin,whole_surahs in cases:
    refs=[]
    for s,a in vs:
        key=f"{s}:{a}"; page=g["verses"][key][0]
        refs.append({"surah":s,"ayah":a,"words":counts[key],"page":page,"lines":len(g["pages"][str(page)]["lines"])})
    if whole_surahs:
        urls=[f"https://download.quranicaudio.com/quran/mahmood_khaleel_al-husaree/{s:03d}.mp3" for s in whole_surahs]
    else:
        urls=[f"https://everyayah.com/data/Husary_128kbps/{s:03d}{a:03d}.mp3" for s,a in vs]
    with (assets/(name+".pcm")).open("wb") as target:
        for i,url in enumerate(urls):
            mp3=assets/"temporary-public.mp3"
            subprocess.run(["curl","-fsSL","--retry","2","--max-time","60",url,"-o",str(mp3)],check=True)
            print("PUBLIC_SOURCE",name,i,hashlib.sha256(mp3.read_bytes()).hexdigest())
            pcm=subprocess.check_output(["ffmpeg","-v","error","-i",str(mp3),"-vn","-ac","1","-ar","16000","-f","s16le","pipe:1"])
            assert pcm and len(pcm)%2==0
            target.write(pcm);mp3.unlink()
    manifest.append({"name":name,"origin":origin,"verses":refs})
    print("GEOMETRY_CASE",name,"pages",sorted({v["page"] for v in refs}),"words",sum(v["words"] for v in refs),"audio_ms",(assets/(name+".pcm")).stat().st_size//32)
(assets/"geometry-cases.json").write_text(json.dumps(manifest))
PY_GEOMETRY
