#!/usr/bin/env python3
"""Offline UI font and priority language glyph contract."""
from pathlib import Path
import unicodedata
import xml.etree.ElementTree as ET
from fontTools.ttLib import TTFont

main = Path("hifz-app/src/main")
res = main / "res"
fonts = res / "font"
license = (main / "assets/licenses/OFL-Inter.txt")
assert (fonts / "inter_ui.xml").is_file(), "Inter must be the bundled Android UI font"
assert "The Inter Project Authors" in license.read_text()
a = "{http://schemas.android.com/apk/res/android}"
family = ET.parse(fonts / "inter_ui.xml").getroot()
for weight in (400, 700):
    row, = [f for f in family if f.get(a + "fontWeight") == str(weight)]
    path = fonts / (row.get(a + "font").split("/")[-1] + ".ttf")
    with TTFont(path) as tt:
        assert tt["OS/2"].usWeightClass == weight
        assert any("Inter" in n.toUnicode() for n in tt["name"].names if n.nameID == 1)
        cmap = tt.getBestCmap()
        assert not any(unicodedata.name(chr(c), "").startswith("ARABIC") for c in cmap)
        for locale in ("values", "values-en", "values-wo"):
            chars = set("ÀÇÉËÑŒàçéëñœŋŊḤḥāīūʿ")
            for xml in (res / locale).glob("*.xml"):
                for node in ET.parse(xml).getroot().findall("string"):
                    chars.update(c for c in unicodedata.normalize("NFC", "".join(node.itertext()))
                                 if unicodedata.name(c, "").startswith("LATIN "))
            missing = sorted(c for c in chars if ord(c) not in cmap)
            assert not missing, f"{locale}: weight {weight} missing {missing}"
            print(f"{locale}: {len(chars)} Latin glyphs supported at weight {weight}")
theme = (res / "values/styles.xml").read_text()
assert theme.count('name="android:fontFamily">@font/inter_ui') == 3
ui = (main / "java/com/quransafeguard/hifz/preview/Ui.java").read_text()
assert "getFont(R.font.inter_ui)" in ui
reader = (main / "assets/hifzreader/index.html").read_text()
assert "font-src data:" in reader and "#pagebadge{" in reader and "font-family:HaafidhInter" in reader
assert not any("font-family" in selector for selector in reader.splitlines() if selector.startswith("#mushaf"))
