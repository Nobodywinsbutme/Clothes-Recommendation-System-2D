"""Hành vi suggest-clothes của AI, chạy không cần Qdrant/CLIP/GPU.

Qdrant, CLIP và thư mục ảnh được thay bằng object giả trong từng test.
"""
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

import numpy as np
import torch
from fastapi import HTTPException

from app import catalog_outfits as studio


def hit(item_id, category, color, attributes, image):
    return SimpleNamespace(
        id=item_id,
        vector=np.array([1.0, 0.0]),
        payload={
            "image": image,
            "category": category,
            "color": color,
            "attributes": attributes,
        },
    )


TOP_FITTED = hit(1, "Blouse", "black", ["slim", "solid"], "img/top-1.jpg")
TOP_LOOSE = hit(2, "Blouse", "white", ["loose", "striped"], "img/top-2.jpg")
TOP_WARM = hit(5, "Blouse", "red", ["slim", "solid"], "img/top-5.jpg")
JEANS = hit(3, "Jeans", "blue", ["denim"], "img/bottom-3.jpg")
CHINOS = hit(4, "Chinos", "beige", ["cotton"], "img/bottom-4.jpg")
SKIRT = hit(6, "Skirt", "black", ["solid"], "img/skirt-6.jpg")
DRESS = hit(7, "Dress", "white", ["lace"], "img/dress-7.jpg")

OLD_TOP = {
    "id": "1", "slot": "top", "category": "Blouse", "color": "black",
    "image": "img/top-1.jpg", "attributes": ["slim", "solid"],
}
OLD_BOTTOM = {
    "id": "3", "slot": "bottom", "category": "Jeans", "color": "blue",
    "image": "img/bottom-3.jpg", "attributes": ["denim"],
}


class FakeQdrant:
    """Trả về hit có category nằm trong filter mà candidates() gửi xuống."""

    def __init__(self, hits):
        self.hits = hits

    def query_points(self, collection_name, query=None, query_filter=None, limit=300,
                     with_vectors=True, **kwargs):
        allowed = set(query_filter.must[0].match.any)
        return SimpleNamespace(points=[
            h for h in self.hits if h.payload["category"] in allowed
        ][:limit])


class FakeClip:
    """Mọi ảnh/câu mô tả có cùng vector để cosine không làm lệch thứ tự."""

    def encode_texts(self, texts):
        return torch.tensor([[1.0, 0.0] for _ in texts])


class StudioRecommendTest(unittest.TestCase):

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.addCleanup(self.temp.cleanup)
        patches = [
            patch.object(studio, "IMAGE_ROOT", self.root),
            patch.object(studio.config, "COLLECTION", "fashion_items"),
            patch.object(studio.random, "random", return_value=0.5),
        ]
        for p in patches:
            p.start()
            self.addCleanup(p.stop)

    def qdrant(self, *hits):
        for h in hits:
            image = h.payload["image"]
            if image.startswith("img/"):
                path = self.root / image[len("img/"):]
                path.parent.mkdir(parents=True, exist_ok=True)
                path.touch()
        return FakeQdrant(list(hits))

    def test_layout_top_with_trousers_returns_top_and_bottom(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + trousers"]},
        })

        self.assertEqual([item["slot"] for item in result], ["top", "bottom"])
        self.assertEqual([item["id"] for item in result], ["1", "3"])
        self.assertEqual(result[0]["category"], "Blouse")
        self.assertEqual(result[1]["category"], "Jeans")
        self.assertEqual(
            set(result[0]),
            {"id", "slot", "category", "color", "image", "attributes"},
        )
        self.assertTrue((self.root / "top-1.jpg").is_file())
        self.assertTrue((self.root / "bottom-3.jpg").is_file())

    def test_layout_top_with_skirt_uses_a_skirt_bottom(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS, SKIRT)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + skirt"]},
        })

        self.assertEqual([item["slot"] for item in result], ["top", "bottom"])
        self.assertEqual(result[1]["category"], "Skirt")
        self.assertEqual(result[1]["id"], "6")

    def test_layout_dress_returns_one_dress_item(self):
        q = self.qdrant(TOP_FITTED, DRESS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Dress"]},
        })

        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["slot"], "dress")
        self.assertEqual(result[0]["id"], "7")
        self.assertEqual(result[0]["category"], "Dress")

    def test_preferences_choose_matching_items(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS)
        clip = FakeClip()

        fitted = studio.recommend(q, clip, {
            "answers": {
                "layout": ["Top + trousers"],
                "fit": ["Fitted"],
                "pattern": ["Solid"],
                "palette": ["Dark neutrals"],
            },
        })
        loose = studio.recommend(q, clip, {
            "answers": {
                "layout": ["Top + trousers"],
                "fit": ["Loose and comfortable"],
                "pattern": ["Stripes"],
            },
        })

        self.assertEqual(fitted[0]["id"], "1")
        self.assertEqual(loose[0]["id"], "2")

    def test_keep_top_reuses_the_old_top_and_excludes_the_old_bottom(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + trousers"]},
            "previous": [OLD_TOP, OLD_BOTTOM],
            "feedback": {"keep": ["Keep the top"]},
        })

        self.assertEqual(result[0], OLD_TOP)
        self.assertEqual(result[1]["slot"], "bottom")
        self.assertNotEqual(result[1]["id"], "3")

    def test_rejecting_pair_bans_only_that_pair(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + trousers"]},
            "previous": [OLD_TOP, OLD_BOTTOM],
            "feedback": {"reason": ["Reject only this pairing"]},
            "popularity": {"pair:1-3": 100},
        })

        self.assertEqual([item["slot"] for item in result], ["top", "bottom"])
        self.assertNotEqual([item["id"] for item in result], ["1", "3"])
        self.assertEqual([item["id"] for item in result], ["1", "4"])

    def test_prior_pairs_are_not_suggested_again(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, JEANS, CHINOS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + trousers"]},
            "priorPairs": ["1-3"],
            "popularity": {"pair:1-3": 100},
        })

        self.assertEqual([item["id"] for item in result], ["1", "4"])

    def test_feedback_only_changes_its_scope(self):
        q = self.qdrant(TOP_FITTED, TOP_LOOSE, TOP_WARM, JEANS, CHINOS)

        result = studio.recommend(q, FakeClip(), {
            "answers": {"layout": ["Top + trousers"]},
            "previous": [OLD_TOP, OLD_BOTTOM],
            "feedback": {
                "reason": ["Color"],
                "scope": ["Top"],
                "palette": ["Warm tones"],
            },
            "popularity": {"item:3": 10},
        })

        self.assertEqual(result[0]["slot"], "top")
        self.assertEqual(result[0]["id"], "5")
        self.assertEqual(result[0]["color"], "red")
        self.assertEqual(result[1]["slot"], "bottom")
        self.assertEqual(result[1]["id"], "3")

    def test_no_eligible_pair_returns_422(self):
        q = self.qdrant(TOP_FITTED, JEANS)

        with self.assertRaises(HTTPException) as caught:
            studio.recommend(q, FakeClip(), {
                "answers": {"layout": ["Top + trousers"]},
                "priorPairs": ["1-3"],
            })

        self.assertEqual(caught.exception.status_code, 422)


if __name__ == "__main__":
    unittest.main()
