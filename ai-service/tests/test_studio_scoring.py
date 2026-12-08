"""Kiểm tra các hệ số của Studio mà không cần GPU, Cloud hay tải model."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import torch

from app import catalog_outfits as studio


class StudioScoringTest(unittest.TestCase):
    def test_all_questionnaire_components_and_lasting_item_adjustment(self):
        old = {"id": "7", "slot": "top"}
        penalties, directions, banned = studio.personal_history([{
            "items": [old], "pair": "7-8",
            "feedback": {"reason": ["Top style"], "fit": ["Fitted"]},
        }])
        self.assertEqual(banned, set())
        answers = {k: [v] for k, v in {
            "occasion": "Work", "style": "Elegant", "fit": "Fitted", "pattern": "Solid",
            "palette": "Dark neutrals", "material": "Cotton", "topType": "Blouse",
        }.items()}
        q, clip = Mock(), Mock()
        q.query_points.return_value.points = [Mock(id=7, vector=[1., 0.], payload={
            "image": "img/a.jpg", "color": "black", "category": "Blouse",
            "attributes": ["satin", "slim", "solid", "cotton"],
        })]
        clip.encode_texts.return_value = torch.tensor([[1., 0.]])
        with tempfile.TemporaryDirectory() as temp, patch.object(studio, "IMAGE_ROOT", Path(temp)), patch.object(studio.random, "random", return_value=0.5):
            (Path(temp) / "a.jpg").touch()
            ranked = studio.candidates(q, clip, [1., 0.], "top", ["Blouse"], answers, set(),
                                       {"item:7": 0.2}, penalties, directions)
        self.assertAlmostEqual(ranked[0][0], 9 - 3 + 1 + .35 + 1 + .3 * .2)

    def test_rejecting_pair_preserves_individual_items(self):
        penalties, directions, banned = studio.personal_history([{
            "items": [{"slot": "top", "id": "7"}, {"slot": "bottom", "id": "8"}],
            "pair": "7-8", "feedback": {"reason": ["Reject only this pairing"]},
        }])
        self.assertFalse(penalties or directions)
        self.assertEqual(banned, {"7-8"})
