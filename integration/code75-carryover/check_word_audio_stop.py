from pathlib import Path
from xml.etree import ElementTree

app = Path("hifz-app/src/main")
review = (app / "java/com/quransafeguard/hifz/preview/VoiceQuickReview.java").read_text()
click = review.split("    private void listenWord(){", 1)[1].split("    private void playWordPart(", 1)[0]
reset = review.split("    private void stopWordAudio(){", 1)[1].split("    private boolean wordPlaybackIsCurrent", 1)[0]
assert "if(wordAudioActive()){stopWordAudio();return;}" in click, (
    "An active word download or player must stop on the next tap, not ignore it or restart"
)
assert click.index("if(wordAudioActive())") < click.index("closeAudio();") < click.index("request.start(")
assert "wordRequest!=null||wordPlayer!=null" in review
assert "request.cancel()" in reset and "releaseLocalPlayer(old)" in reset
assert "refreshWordAudioAction();" in reset
assert "listenedCorrectionWord=" not in reset
assert "wordRequest!=request" in click and "wordPlaybackIsCurrent(generation,target)" in click
for language in ("values", "values-en", "values-wo"):
    tree = ElementTree.parse(app / f"res/{language}/quranhive_strings.xml")
    assert tree.find("./string[@name='voice_quranhive_stop']") is not None, language
print("Word audio stop source contract and FR/EN/WO labels passed")
