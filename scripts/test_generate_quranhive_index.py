import unittest
from generate_quranhive_index import geometry_inventory, mapping_inventory, compatible_rows
from pathlib import Path
import os

class InventoryTest(unittest.TestCase):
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
