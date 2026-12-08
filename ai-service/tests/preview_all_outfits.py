"""Chạy từ gốc repo: python ai-service/tests/preview_all_outfits.py

So sánh Studio hiện tại với cùng bộ chấm điểm sau khi ánh xạ nhãn và đường dẫn
ảnh trong bộ nhớ. Mở experiments/all_outfits_preview.html để xem ảnh kết quả.
"""
import html
import json
import random
import sys
from pathlib import Path
from unittest.mock import patch

import numpy as np
import torch
from fastapi import HTTPException
from qdrant_client import QdrantClient, models

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ai-service"))
from app import catalog_outfits as studio
from app.clip_utils import load_clip

CASES = [
    ("School", "Top + trousers", "Simple and easy to wear", "Light neutrals"),
    ("Work", "Top + trousers", "Elegant", "Dark neutrals"),
    ("Street / casual outing", "Top + trousers", "Active", "Cool tones"),
    ("Date", "Top + skirt", "Soft / gentle", "Warm tones"),
    ("Party", "Dress", "Edgy", "Dark neutrals"),
    ("Work", "Top + skirt", "Elegant", "Light neutrals"),
    ("School", "Top + skirt", "Simple and easy to wear", "Cool tones"),
    ("Date", "Dress", "Elegant", "Warm tones"),
    ("Street / casual outing", "Top + trousers", "Edgy", "Accent color"),
    ("Party", "Top + skirt", "Edgy", "Accent color"),
]


class PreviewCatalog:
    """Chỉ ở lượt đối chứng: mở rộng bộ lọc theo nhãn thật và trỏ về ảnh thật trên đĩa."""

    def __init__(self, client):
        self.client = client

    def query_points(self, *args, **kwargs):
        category = kwargs["query_filter"].must[0].match
        aliases = {
            tuple(studio.TOPS): ["top", "Shirts & Tops", "sweater", "cardigan"],
            tuple(studio.PANTS): ["pants", "Pants", "shorts"],
            ("Skirt",): ["skirt", "Skirts"],
            ("Dress",): ["dress", "Dresses"],
        }
        category.any = [*category.any, *aliases.get(tuple(category.any), [])]
        result = self.client.query_points(*args, **kwargs)
        for hit in result.points:
            hit.payload = dict(hit.payload, image="img/" + hit.payload["image"])
        return result


def main():
    seed = ROOT / "data/all_outfits/seed"
    items = [json.loads(s) for s in (seed / "items.jsonl").read_text(encoding="utf8").splitlines()]
    vectors = np.load(seed / "vectors.npy")
    client = QdrantClient(":memory:")
    client.create_collection("all_outfits", vectors_config=models.VectorParams(size=512, distance=models.Distance.COSINE))
    client.upsert("all_outfits", points=[
        models.PointStruct(id=item["id"], vector=vector.tolist(), payload=item)
        for item, vector in zip(items, vectors, strict=True)
    ])
    assert client.count("all_outfits").count == 418
    torch.set_num_threads(4)
    clip = load_clip("ViT-B-32", "openai", "cpu")
    sections = []
    with patch.object(studio.config, "COLLECTION", "all_outfits"):
        for n, case in enumerate(CASES, 1):
            answers = {key: [value] for key, value in zip(("occasion", "layout", "style", "palette"), case)}
            random.seed(n)
            try:
                current = studio.recommend(client, clip, {"answers": answers})
                baseline = f"{len(current)} món"
            except HTTPException as exc:
                baseline = f"{exc.status_code} · {exc.detail}"
            random.seed(n)
            with patch.object(studio, "IMAGE_ROOT", ROOT / "data"):
                look = studio.recommend(PreviewCatalog(client), clip, {"answers": answers})
            photos = []
            for item in look:
                path = item["image"].removeprefix("img/")
                assert (ROOT / "data" / path).is_file()
                label = html.escape(f"{item['category']} · {item['color']} · {item['id']}")
                photos.append(f'<figure><img src="../data/{html.escape(path, quote=True)}"><figcaption>{label}</figcaption></figure>')
            print(n, baseline, [f"{i['category']} / {i['color']}" for i in look], flush=True)
            sections.append(f"<section><h2>{n}. {' · '.join(case)}</h2><p>Luồng hiện tại: {baseline}</p>"
                            f"<div>{''.join(photos)}</div></section>")
    report = ROOT / "experiments/all_outfits_preview.html"
    report.parent.mkdir(exist_ok=True)
    report.write_text('<!doctype html><meta charset="utf-8"><title>10 bộ thử nghiệm</title>'
                      '<style>body{font:16px system-ui;margin:2rem}section{border-top:1px solid #ccc}'
                      'div{display:flex;flex-wrap:wrap}figure{margin:0 1rem 1rem 0}img{width:205px;height:235px;object-fit:contain;background:#eee}</style>'
                      '<h1>10 bộ thử từ all_outfits</h1><p>Ảnh bên dưới là kết quả sau ánh xạ nhãn và đường dẫn trong bộ nhớ.</p>'
                      + ''.join(sections), encoding="utf8")


if __name__ == "__main__":
    main()
