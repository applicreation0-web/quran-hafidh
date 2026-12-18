import unittest
from generate_quranhive_index import geometry_inventory, mapping_inventory, compatible_rows
from pathlib import Path
import os

class InventoryTest(unittest.TestCase):
    def test_explicit_audio_alignments(self):
        from generate_quranhive_index import reference_rows
        geometry = geometry_inventory(Path("hifz-app/src/main/word-source/quran-ws-v1.1.2"))
        mapping = mapping_inventory(Path(os.environ["QH_MAPPING"]))
        refs = reference_rows(geometry, mapping)
        self.assertEqual(set(refs), geometry)
        self.assertEqual(refs[(2,181,3)].sources, ((2,164,27),))
        self.assertEqual(refs[(2,181,4)].sources, ((2,17,8),))
        self.assertEqual(refs[(8,6,6)].sources, ((8,6,5),))
        self.assertEqual(refs[(13,37,10)].sources, ((13,37,9),))
        self.assertEqual(refs[(15,7,1)].sources, ((15,7,1),(15,7,2)))
        self.assertEqual(refs[(15,7,2)].sources, ((15,7,3),))
        self.assertEqual(refs[(37,130,3)].sources, refs[(37,130,4)].sources)
        self.assertNotEqual(refs[(37,130,3)].text, refs[(37,130,4)].text)

    def test_book_and_five_tokenization_exclusions(self):
        geometry = geometry_inventory(Path("hifz-app/src/main/word-source/quran-ws-v1.1.2"))
        mapping = mapping_inventory(Path(os.environ["QH_MAPPING"]))
        accepted, incompatible = compatible_rows(geometry, mapping)
        self.assertEqual(len(geometry), 77432)
        self.assertEqual(set(incompatible), {(2,181),(8,6),(13,37),(15,7),(37,130)})
        self.assertTrue(all(k in accepted for k in [(1,1,4),(2,282,128),(48,29,54),(49,1,1),(114,6,3)]))
        self.assertFalse(any(k[:2] in incompatible for k in accepted))
        self.assertTrue(accepted[(2,17,1)].startswith("م"))

if __name__ == "__main__":
    unittest.main()
