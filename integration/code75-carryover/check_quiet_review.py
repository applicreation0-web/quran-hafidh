"""Static presentation guard; final rendering is checked on the Android emulator."""
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2] / "hifz-app" / "src" / "main"
java = root / "java/com/quransafeguard/hifz/preview"
review = (java / "VoiceQuickReview.java").read_text()
reader = (root / "assets/hifzreader/reader.js").read_text()
settings = (java / "SettingsActivity.java").read_text()
deferred = reader.split("function markDeferredVoiceReferences(", 1)[-1].split("function safeVoiceFallback(", 1)[0] if "function markDeferredVoiceReferences(" in reader else ""
assert "var outline=" not in review and "var focus='M'" not in review, "No closed contour or corner frame around a word"
assert "createElementNS" not in deferred, "A deferred word must not acquire a frame"
assert "data-voice-mark':'highlight'" in review and "voiceHitChoices(" in review, "One simple wash and exact touch geometry"
assert "R.string.voice_quranhive_credit" not in review, "No source credit in the correction panel"
assert "R.string.voice_quranhive_attribution" in settings, "Licensing remains reachable in About"
for lang in ("values","values-en","values-wo"):
    labels = ET.parse(root / "res" / lang / "quranhive_strings.xml")
    values = {s.attrib["name"]: s.text for s in labels.getroot()}
    assert "QuranHive" not in values["voice_quranhive_listen"], "No source brand in accessible button name"
    assert "QuranHive" in values["voice_quranhive_attribution"], "Retain the complete credit"
assert "width>=720&&height>=320" in review, "Landscape phone keeps controls beside the Mushaf"
assert "Ui.dp(activity,48+visibleChoices*48+3)" in review, "Two overlapping words fit at full touch height"
print("Correction presentation guard passed in French, English and Wolof")
