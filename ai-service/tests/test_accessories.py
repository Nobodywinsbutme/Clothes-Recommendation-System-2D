import json
import unittest
from pathlib import Path
from types import SimpleNamespace

from app.accessories import select_accessories


class AccessoriesTest(unittest.TestCase):
    def test_catalog_and_color_matching(self):
        repo = Path(__file__).resolve().parents[2]
        root = repo / "data/all_outfits/items"
        rows = [json.loads(line) for line in (repo / "seed/all_outfits/items.jsonl").read_text().splitlines()]
        hits = [SimpleNamespace(id=row["id"], payload=row, score=.5) for row in rows]
        for slot in ("top", "dress"):
            garments = [{"id": "1", "slot": slot, "color": "black"}]
            extras = select_accessories(hits, garments, root, {"white"}, {})
            self.assertEqual([i["slot"] for i in extras], ["shoes", "bag", "accessory"])
            self.assertEqual(len({i["id"] for i in extras}), 3)
            self.assertTrue(all(i["color"] == "black" for i in extras))
            self.assertEqual(select_accessories(hits, garments, root / "missing", set(), {}), [])

    def test_review_filters_original_and_saved_paths(self):
        from app.photo_review import EXCLUDED_PHOTOS, approved
        repo = Path(__file__).resolve().parents[2]
        root = repo / "data/all_outfits/items"
        rows = [json.loads(line) for line in (repo / "seed/all_outfits/items.jsonl").read_text().splitlines()]
        names = {Path(row["image"]).name for row in rows}
        self.assertTrue(EXCLUDED_PHOTOS <= names)
        self.assertFalse(approved("img/pinterest_004957fe49096735a7069d6961b72fa8_00.jpg"))
        for row in rows:
            name = Path(row["image"]).name
            self.assertEqual(approved(row["image"]), approved("img/" + name))
        rejected = [SimpleNamespace(id=row["id"], payload=row, score=1)
                    for row in rows if not approved(row["image"])]
        self.assertEqual(select_accessories(rejected, [], root, set(), {}), [])
