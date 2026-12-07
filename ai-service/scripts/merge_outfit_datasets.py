"""Create one portable catalog from the earlier Pinterest and user outfit sets.

Run from the repository root:
    PYTHONPATH=data/.python-deps python3 ai-service/scripts/merge_outfit_datasets.py
The source datasets are only read. The output is data/all_outfits/ and a ZIP.
"""

import csv
import html
import json
import shutil
import zipfile
from pathlib import Path

import numpy as np


ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "data"
OLD = DATA / "pinterest-subset"
NEW = DATA / "user_outfits"
DEST = DATA / "all_outfits"


def read_jsonl(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()
            if line.strip()]


def write_jsonl(path, rows):
    path.write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows),
                    encoding="utf-8")


def copy_image(relative_path, target):
    source = DATA / relative_path
    if not source.is_file():
        raise FileNotFoundError(source)
    if target.exists():
        raise ValueError(f"Duplicate output image: {target}")
    shutil.copy2(source, target)


def merged_records():
    old_items = read_jsonl(OLD / "seed/items.jsonl")
    new_items = read_jsonl(NEW / "seed/items.jsonl")
    old_outfits = read_jsonl(OLD / "seed/outfits.jsonl")
    new_outfits = read_jsonl(NEW / "outfits.jsonl")
    old_vec = np.load(OLD / "seed/vectors.npy")
    new_vec = np.load(NEW / "seed/vectors.npy")
    if len(old_items) != old_vec.shape[0] or len(new_items) != new_vec.shape[0]:
        raise ValueError("Items and CLIP vectors must have identical order and count")
    if old_vec.shape[1] != new_vec.shape[1] or old_vec.shape[1] != 512:
        raise ValueError("Both datasets must use the same 512-dimensional CLIP model")

    rows = []
    groups = []
    for outfit in old_outfits:
        signature = outfit["id"]
        original_source = outfit["image"]
        source_name = f"pinterest_{signature}.jpg"
        copy_image(original_source, DEST / "source" / source_name)
        groups.append({
            "outfit_id": f"pinterest_{signature}",
            "dataset": "pinterest_complete_the_look",
            "source_image": f"all_outfits/source/{source_name}",
            "style": "unknown",
            "item_ids": outfit["item_ids"],
        })
    for item in old_items:
        original_name = Path(item["image"]).name
        filename = f"pinterest_{original_name}"
        copy_image(item["image"], DEST / "items" / filename)
        rows.append({
            **item,
            "item_code": Path(filename).stem,
            "image": f"all_outfits/items/{filename}",
            "outfit_id": f"pinterest_{item['outfit_id']}",
            "source_image": f"all_outfits/source/pinterest_{item['outfit_id']}.jpg",
            "dataset": "pinterest_complete_the_look",
            "style": "unknown",
            "review_note": "",
        })
    for outfit in new_outfits:
        source_name = outfit["outfit_id"] + ".webp"
        copy_image(outfit["source_image"], DEST / "source" / source_name)
        groups.append({
            "outfit_id": outfit["outfit_id"],
            "dataset": "user_collages",
            "source_image": f"all_outfits/source/{source_name}",
            "style": outfit["style"],
            "item_ids": [],
        })
    new_group_by_id = {group["outfit_id"]: group for group in groups
                       if group["dataset"] == "user_collages"}
    for item in new_items:
        filename = Path(item["image"]).name
        copy_image(item["image"], DEST / "items" / filename)
        new_group_by_id[item["outfit_id"]]["item_ids"].append(item["id"])
        rows.append({
            **item,
            "image": f"all_outfits/items/{filename}",
            "source_image": f"all_outfits/source/{item['outfit_id']}.webp",
            "dataset": "user_collages",
        })
    return rows, groups, np.concatenate((old_vec, new_vec), axis=0)


def create_gallery(rows, groups):
    by_id = {row["id"]: row for row in rows}
    parts = ['<!doctype html><meta charset="utf-8"><title>All outfits</title>',
             '<style>body{font:15px system-ui;background:#f5f5f4;margin:24px}'
             'section{margin:24px 0;padding:18px;background:white;border-radius:14px}'
             '.layout{display:flex;gap:18px;align-items:start;flex-wrap:wrap}'
             '.original{width:170px}.items{display:flex;gap:10px;flex-wrap:wrap;flex:1}'
             'figure{margin:0;width:125px}figure img{width:125px;height:160px;'
             'object-fit:contain;background:#eee}figcaption{font-size:12px}</style>',
             '<h1>49 outfits · 264 items</h1><p>Ảnh collage gốc và từng món trong cùng bộ.</p>']
    for outfit in groups:
        source = html.escape(outfit["source_image"].removeprefix("all_outfits/"))
        parts.append(f'<section><h2>{html.escape(outfit["outfit_id"])} · '
                     f'{html.escape(outfit["style"])}</h2><div class="layout">'
                     f'<a href="{source}"><img class="original" src="{source}"></a>'
                     '<div class="items">')
        for item_id in outfit["item_ids"]:
            item = by_id[item_id]
            path = html.escape(item["image"].removeprefix("all_outfits/"))
            code = html.escape(item["item_code"])
            parts.append(f'<figure><a href="{path}"><img loading="lazy" src="{path}"></a>'
                         f'<figcaption>{code} · {html.escape(item["category"])}</figcaption></figure>')
        parts.append('</div></div></section>')
    (DEST / "gallery.html").write_text("\n".join(parts), encoding="utf-8")


def main():
    if DEST.exists():
        raise SystemExit(f"Output already exists: {DEST}. Move it aside before rebuilding.")
    (DEST / "items").mkdir(parents=True)
    (DEST / "source").mkdir()
    try:
        rows, groups, vectors = merged_records()
        if len(rows) != 264 or len(groups) != 49:
            raise ValueError(f"Unexpected merged counts: {len(rows)} items, {len(groups)} outfits")
        ids = [row["id"] for row in rows]
        outfit_ids = [group["outfit_id"] for group in groups]
        if len(ids) != len(set(ids)) or len(outfit_ids) != len(set(outfit_ids)):
            raise ValueError("Merged IDs must be unique")
        if set(ids) != {item_id for group in groups for item_id in group["item_ids"]}:
            raise ValueError("Outfit-to-item relation is incomplete")
        write_jsonl(DEST / "items.jsonl", rows)
        write_jsonl(DEST / "outfits.jsonl", groups)
        columns = ["id", "item_code", "image", "category", "category_type", "color",
                   "style", "outfit_id", "source_image", "dataset", "source_url",
                   "attributes", "review_note", "bbox_xyxy"]
        with (DEST / "items.csv").open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=columns)
            writer.writeheader()
            for row in rows:
                writer.writerow({k: json.dumps(row[k], ensure_ascii=False) if isinstance(row.get(k), (list, dict))
                                 else row.get(k, "") for k in columns})
        seed = DEST / "seed"
        seed.mkdir()
        write_jsonl(seed / "items.jsonl", rows)
        write_jsonl(seed / "outfits.jsonl", groups)
        np.save(seed / "vectors.npy", vectors)
        (seed / "meta.json").write_text(json.dumps({"model": "ViT-B-32/openai",
                                                   "items": len(rows), "outfits": len(groups),
                                                   "vector_dim": int(vectors.shape[1]),
                                                   "datasets": ["pinterest_complete_the_look", "user_collages"]},
                                                  indent=2), encoding="utf-8")
        create_gallery(rows, groups)
        (DEST / "README.md").write_text(
            "# All outfits\n\n49 outfits / 264 items from `pinterest-subset` and `user_outfits`. "
            "Open `gallery.html` to review. `items.csv` or `items.jsonl` is the single catalog; "
            "`outfits.jsonl` groups items by outfit. Paths in metadata are relative to the "
            "project's `data/` directory. `source/` preserves each collage, and `items/` "
            "holds individual pieces. Pinterest Complete The Look has no style labels, so "
            "those rows use `style=unknown`. The `review_note` field marks user crops that "
            "need visual inspection. `seed/` contains the aligned 264×512 CLIP vectors "
            "and numeric IDs for Qdrant; import into a distinct collection.\n",
            encoding="utf-8")
        archive = DATA / "all_outfits.zip"
        with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED,
                             compresslevel=6) as z:
            for path in sorted(DEST.rglob("*")):
                if path.is_file():
                    z.write(path, path.relative_to(DATA))
        print(f"Merged {len(groups)} outfits and {len(rows)} items into {DEST}")
        print(f"Archive: {archive}")
    except Exception:
        shutil.rmtree(DEST)
        raise


if __name__ == "__main__":
    main()
