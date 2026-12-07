"""Append the December collage batch to the portable all_outfits dataset.

Run with the original -21.webp .. -39.webp files in --input-dir. The duplicate
-17(1).webp is checked and skipped. Existing item/vector order is preserved.
"""

import argparse
import csv
import hashlib
import html
import json
import os
import shutil
import tempfile
import zipfile
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image

from build_user_outfits import isolate


ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "data"
BASE = DATA / "all_outfits"

# Each box is measured against a 675 x 1200 reference image. A pair is one item.
# Unrelated props (hair photos, earphones, cameras, drinks, books, perfume,
# stationery, magazines) are excluded.
# Values: (category, color, left, top, right, bottom).
BOXES = {
    21: [
        ("top", "light blue striped", 30, 125, 411, 489),
        ("glasses", "clear", 397, 159, 629, 239),
        ("shorts", "dark indigo", 54, 506, 429, 909),
        ("shoes", "navy blue", 45, 922, 371, 1117),
    ],
    22: [
        ("top", "green striped", 14, 143, 341, 610),
        ("earrings", "black", 338, 76, 449, 161),
        ("necklace", "green", 557, 125, 665, 527),
        ("shorts", "denim blue", 181, 511, 670, 1045),
        ("shoes", "black", 0, 934, 288, 1198),
    ],
    23: [
        ("dress", "navy polka dot", 25, 77, 349, 662),
        ("bag", "brown", 327, 333, 638, 780),
        ("boots", "dark brown", 37, 840, 341, 1182),
    ],
    24: [
        ("top", "white", 18, 157, 496, 549),
        ("beanie", "gray", 475, 56, 647, 201),
        ("glasses", "black", 495, 202, 653, 278),
        ("pants", "white", 62, 562, 467, 1194),
        ("ring", "silver", 428, 689, 494, 771),
        ("belt", "brown", 435, 781, 657, 860),
        ("shoes", "brown", 458, 916, 661, 1177),
    ],
    25: [
        ("top", "light blue", 9, 157, 454, 601),
        ("necklace", "gold", 431, 0, 656, 316),
        ("bracelet", "multicolor", 464, 304, 666, 466),
        ("bracelet", "gold", 463, 449, 602, 663),
        ("earrings", "gold", 474, 669, 670, 874),
        ("shorts", "brown", 34, 601, 472, 952),
        ("bag", "brown", 5, 837, 284, 1180),
        ("shoes", "gray", 375, 848, 665, 1190),
    ],
    26: [
        ("sweater", "light gray", 55, 109, 492, 477),
        ("pants", "denim blue", 95, 493, 485, 1132),
        ("loafers", "black", 455, 778, 654, 1093),
    ],
    27: [
        ("top", "olive", 145, 69, 544, 455),
        ("belt", "charcoal", 214, 446, 487, 529),
        ("pants", "black", 96, 490, 582, 1056),
        ("shoes", "olive", 480, 980, 660, 1194),
    ],
    28: [
        ("top", "sage green", 27, 45, 508, 556),
        ("shorts", "gray plaid", 214, 540, 665, 958),
        ("sandals", "dark brown", 45, 926, 421, 1196),
    ],
    29: [
        ("dress", "white", 26, 28, 433, 617),
        ("necklace", "gold", 347, 18, 612, 342),
        ("watch", "gold", 526, 344, 648, 669),
        ("bag", "brown", 303, 573, 667, 1005),
        ("boots", "brown", 49, 831, 323, 1188),
    ],
    30: [
        ("top", "navy white striped", 5, 73, 443, 491),
        ("pants", "dark indigo", 63, 511, 428, 1187),
        ("bracelet", "silver", 411, 660, 582, 792),
        ("shoes", "navy", 424, 821, 657, 1172),
    ],
    31: [
        ("hat", "navy", 115, 8, 380, 213),
        ("top", "navy white striped", 25, 201, 518, 686),
        ("watch", "silver", 517, 357, 640, 525),
        ("shorts", "denim blue", 35, 733, 526, 1186),
        ("shoes", "blue", 440, 601, 671, 890),
    ],
    32: [
        ("top", "dark brown", 321, 46, 666, 475),
        ("bag", "brown plaid", 38, 323, 281, 565),
        ("scarf", "brown plaid", 0, 573, 239, 861),
        ("sunglasses", "brown", 225, 566, 336, 824),
        ("skirt", "dark denim", 326, 499, 657, 1150),
        ("shoes", "black", 52, 861, 244, 1148),
    ],
    33: [
        ("necklace", "gold", 33, 47, 174, 336),
        ("watch", "gold", 339, 67, 448, 275),
        ("top", "navy", 106, 271, 329, 607),
        ("belt", "brown", 110, 601, 354, 635),
        ("pants", "dark indigo", 92, 642, 376, 1177),
        ("bag", "brown", 365, 386, 624, 744),
        ("shoes", "brown", 413, 852, 638, 1142),
    ],
    34: [
        ("glasses", "black", 322, 100, 674, 223),
        ("watch", "gold", 340, 232, 455, 430),
        ("ring", "silver", 465, 282, 651, 402),
        ("top", "light blue striped", 5, 274, 338, 641),
        ("cardigan", "navy", 330, 425, 672, 779),
        ("pants", "denim blue", 5, 630, 339, 1190),
        ("loafers", "black", 377, 821, 629, 1180),
    ],
    35: [
        ("bag", "burgundy", 17, 193, 238, 498),
        ("top", "multicolor plaid", 215, 187, 476, 507),
        ("socks", "cream", 478, 226, 655, 434),
        ("glasses", "brown", 467, 396, 659, 550),
        ("skirt", "light denim", 176, 523, 535, 804),
        ("shoes", "burgundy", 75, 505, 193, 815),
    ],
    36: [
        ("top", "red plaid", 116, 297, 395, 650),
        ("hairband", "black", 406, 213, 537, 446),
        ("skirt", "dark denim", 77, 650, 433, 869),
        ("shoes", "black", 380, 898, 608, 1141),
    ],
    37: [
        ("top", "olive striped", 78, 82, 426, 518),
        ("hairband", "brown", 468, 142, 636, 439),
        ("bracelet", "silver", 421, 554, 640, 755),
        ("skirt", "dark denim", 29, 570, 473, 838),
        ("shoes", "brown", 45, 844, 344, 1175),
        ("socks", "cream", 386, 841, 592, 1154),
    ],
    38: [
        ("top", "light blue", 100, 46, 404, 459),
        ("skirt", "cream floral", 15, 461, 436, 736),
        ("shoes", "light blue", 243, 781, 654, 1155),
    ],
    39: [
        ("necklace", "silver", 99, 48, 257, 312),
        ("top", "white lace", 354, 51, 635, 368),
        ("skirt", "pale blue", 335, 381, 668, 925),
        ("bag", "pale blue", 52, 938, 331, 1081),
        ("shoes", "pale blue", 375, 937, 628, 1170),
    ],
}

STYLES = {
    21: "preppy casual", 22: "y2k casual", 23: "vintage feminine",
    24: "minimal streetwear", 25: "y2k feminine", 26: "minimal casual",
    27: "grunge streetwear", 28: "outdoor casual", 29: "romantic vintage",
    30: "preppy casual", 31: "retro streetwear", 32: "classic vintage",
    33: "vintage casual", 34: "preppy layered", 35: "y2k feminine",
    36: "y2k feminine", 37: "coquette vintage", 38: "soft feminine",
    39: "romantic feminine",
}

REVIEW = {
    (22, "shoes"): "shoes touch the edge of the source collage",
    (22, "shorts"): "shoe touches a corner of the shorts in the collage",
    (24, "pants"): "pants nearly touch the belt and shoes",
    (27, "top"): "two layered shirts form one item in the source",
    (27, "belt"): "belt overlaps the pants",
    (27, "pants"): "green shoe touches the trouser hem in the collage",
    (31, "shorts"): "blue shoe overlaps the upper corner of the shorts crop",
    (35, "shoes"): "only one shoe is visible in the collage",
}

TYPE = {
    "top": "upper", "sweater": "upper", "cardigan": "upper",
    "pants": "lower", "shorts": "lower", "skirt": "lower", "dress": "full",
}


def read_jsonl(path):
    return [json.loads(s) for s in path.read_text(encoding="utf-8").splitlines() if s]


def write_jsonl(path, rows):
    path.write_text("".join(json.dumps(x, ensure_ascii=False) + "\n" for x in rows), encoding="utf-8")


def crop_item(original, bg, number, category, color, coords):
    chosen_category = "top" if (number, category) == (35, "socks") else category
    image = isolate(original.crop(coords), bg, chosen_category, color)
    if (number, category) == (27, "pants"):
        pixels = np.array(image)
        rgb = pixels[:,:,:3].astype(np.int16)
        yy, xx = np.indices(rgb.shape[:2])
        global_x = coords[0] + xx
        global_y = coords[1] + yy
        lower_right = (global_x > 470*original.width/675) & (global_y > 960*original.height/1200)
        olive_or_brown = (rgb.max(axis=2)-rgb.min(axis=2) > 10) & (rgb.mean(axis=2) > 34)
        pixels[lower_right & olive_or_brown,3] = 0
        image = Image.fromarray(pixels)
    return image


def add_items(stage, input_dir, existing_items, existing_groups):
    counters = Counter()
    for item in existing_items:
        code = item.get("item_code", "")
        prefix, sep, suffix = code.rpartition("_")
        if sep and suffix.isdigit():
            counters[prefix] = max(counters[prefix], int(suffix))
    used_ids = {item["id"] for item in existing_items}
    existing_outfits = {group["outfit_id"] for group in existing_groups}
    added = []
    for number in sorted(BOXES):
        outfit_id = f"outfit_{number-1:03d}"
        if outfit_id in existing_outfits:
            raise ValueError(f"Already added: {outfit_id}")
        source = input_dir / f"-{number}.webp"
        if not source.is_file():
            raise FileNotFoundError(source)
        source_name = outfit_id + ".webp"
        shutil.copy2(source, stage / "source" / source_name)
        item_ids = []
        with Image.open(source) as original:
            original = original.convert("RGB")
            w, h = original.size
            rgb = np.asarray(original)
            bg = np.median(np.array([rgb[0,0], rgb[0,-1], rgb[0,w//2]]), axis=0)
            for category, color, left, top, right, bottom in BOXES[number]:
                coords = (max(0, round(left*w/675)), max(0, round(top*h/1200)),
                          min(w, round(right*w/675)), min(h, round(bottom*h/1200)))
                if coords[0] >= coords[2] or coords[1] >= coords[3]:
                    raise ValueError((number, category, coords))
                counters[category] += 1
                code = f"{category}_{counters[category]:03d}"
                item_id = int.from_bytes(hashlib.blake2b(code.encode(), digest_size=8).digest(), "big")
                if item_id in used_ids or (stage / "items" / f"{code}.png").exists():
                    raise ValueError(f"Duplicate item code or numeric ID: {code}")
                used_ids.add(item_id)
                image = crop_item(original, bg, number, category, color, coords)
                image.save(stage / "items" / f"{code}.png", optimize=True)
                item_ids.append(item_id)
                added.append({
                    "id": item_id, "item_code": code,
                    "image": f"all_outfits/items/{code}.png",
                    "category": category, "category_type": TYPE.get(category, "accessory"),
                    "color": color, "style": STYLES[number],
                    "attributes": [STYLES[number]], "outfit_id": outfit_id,
                    "source_image": f"all_outfits/source/{source_name}",
                    "dataset": "user_collages", "review_note": REVIEW.get((number, category), ""),
                    "bbox_xyxy": list(coords),
                })
        existing_groups.append({
            "outfit_id": outfit_id, "dataset": "user_collages",
            "source_image": f"all_outfits/source/{source_name}",
            "style": STYLES[number], "item_ids": item_ids,
        })
    return added


def refresh_items(stage, existing_items, existing_groups):
    by_id = {item["id"]: item for item in existing_items}
    refreshed = []
    for number in sorted(BOXES):
        outfit_id = f"outfit_{number-1:03d}"
        groups = [group for group in existing_groups if group["outfit_id"] == outfit_id]
        if len(groups) != 1 or len(groups[0]["item_ids"]) != len(BOXES[number]):
            raise ValueError(f"Missing or changed group: {outfit_id}")
        source = stage / "source" / f"{outfit_id}.webp"
        with Image.open(source) as original:
            original = original.convert("RGB")
            w,h = original.size
            rgb = np.asarray(original)
            bg = np.median(np.array([rgb[0,0],rgb[0,-1],rgb[0,w//2]]),axis=0)
            for item_id, row in zip(groups[0]["item_ids"], BOXES[number]):
                category,color,left,top,right,bottom = row
                item = by_id[item_id]
                if item["category"] != category:
                    raise ValueError((outfit_id, item["category"], category))
                coords = (max(0,round(left*w/675)),max(0,round(top*h/1200)),
                          min(w,round(right*w/675)),min(h,round(bottom*h/1200)))
                item["bbox_xyxy"] = list(coords)
                item["review_note"] = REVIEW.get((number,category), "")
                image = crop_item(original, bg, number, category, color, coords)
                image.save(stage / "items" / Path(item["image"]).name, optimize=True)
                refreshed.append(item)
    return refreshed


def embed(stage, records):
    import torch
    import open_clip

    model, _, preprocess = open_clip.create_model_and_transforms(
        "ViT-B-32", pretrained="openai", cache_dir=str(DATA / ".cache/clip"))
    device = "mps" if torch.backends.mps.is_available() else "cpu"
    model = model.to(device).eval()
    chunks = []
    with torch.no_grad():
        for start in range(0, len(records), 16):
            images = []
            for row in records[start:start+16]:
                with Image.open(stage / "items" / Path(row["image"]).name) as crop:
                    white = Image.new("RGB", crop.size, "white")
                    white.paste(crop, mask=crop.getchannel("A"))
                    images.append(preprocess(white))
            tensor = torch.stack(images).to(device)
            vectors = torch.nn.functional.normalize(model.encode_image(tensor).float(), dim=-1)
            chunks.append(vectors.cpu().numpy().astype(np.float16))
    return np.concatenate(chunks)


def gallery(stage, items, groups):
    by_id = {item["id"]: item for item in items}
    parts = ['<!doctype html><meta charset="utf-8"><title>All outfits</title>',
             '<style>body{font:15px system-ui;background:#f5f5f4;margin:24px}'
             'section{margin:24px 0;padding:18px;background:white;border-radius:14px}'
             '.layout{display:flex;gap:18px;align-items:start;flex-wrap:wrap}'
             '.original{width:170px}.items{display:flex;gap:10px;flex-wrap:wrap;flex:1}'
             'figure{margin:0;width:125px}figure img{width:125px;height:160px;'
             'object-fit:contain;background:#eee}figcaption{font-size:12px}</style>',
             f'<h1>{len(groups)} outfits · {len(items)} items</h1>']
    for group in groups:
        source = html.escape(Path(group["source_image"]).name)
        parts.append(f'<section><h2>{html.escape(group["outfit_id"])} · '
                     f'{html.escape(group["style"])}</h2><div class="layout">'
                     f'<a href="source/{source}"><img class="original" src="source/{source}"></a>'
                     '<div class="items">')
        for item_id in group["item_ids"]:
            item = by_id[item_id]
            path = html.escape(Path(item["image"]).name)
            parts.append(f'<figure><a href="items/{path}"><img loading="lazy" src="items/{path}"></a>'
                         f'<figcaption>{html.escape(item["item_code"])} · '
                         f'{html.escape(item["category"])}</figcaption></figure>')
        parts.append('</div></div></section>')
    (stage / "gallery.html").write_text("\n".join(parts), encoding="utf-8")


def write_metadata(stage, items, groups, vectors):
    if len(items) != vectors.shape[0] or vectors.shape[1] != 512:
        raise ValueError("Item count and CLIP vectors must match")
    if len({item["id"] for item in items}) != len(items):
        raise ValueError("Duplicate numeric item ID")
    if len({item["item_code"] for item in items}) != len(items):
        raise ValueError("Duplicate item code")
    if len({g["outfit_id"] for g in groups}) != len(groups):
        raise ValueError("Duplicate outfit ID")
    if {item["id"] for item in items} != {id for g in groups for id in g["item_ids"]}:
        raise ValueError("Orphaned item or outfit reference")
    if not all((stage / "items" / Path(item["image"]).name).is_file() and
               (stage / "source" / Path(item["source_image"]).name).is_file()
               for item in items):
        raise ValueError("Missing image referenced by metadata")
    write_jsonl(stage / "items.jsonl", items)
    write_jsonl(stage / "outfits.jsonl", groups)
    columns = ["id", "item_code", "image", "category", "category_type", "color",
               "style", "outfit_id", "source_image", "dataset", "source_url",
               "attributes", "review_note", "bbox_xyxy"]
    with (stage / "items.csv").open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=columns)
        writer.writeheader()
        for item in items:
            writer.writerow({k: json.dumps(item[k], ensure_ascii=False)
                             if isinstance(item.get(k), (list, dict)) else item.get(k, "")
                             for k in columns})
    seed = stage / "seed"
    write_jsonl(seed / "items.jsonl", items)
    write_jsonl(seed / "outfits.jsonl", groups)
    np.save(seed / "vectors.npy", vectors)
    (seed / "meta.json").write_text(json.dumps({
        "model": "ViT-B-32/openai", "items": len(items), "outfits": len(groups),
        "vector_dim": 512, "datasets": ["pinterest_complete_the_look", "user_collages"],
        "duplicate_source_skipped": "-17(1).webp",
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    gallery(stage, items, groups)
    (stage / "README.md").write_text(
        f"# All outfits\n\n{len(groups)} outfits / {len(items)} items. Open `gallery.html` "
        "to review. `items.csv` and `items.jsonl` are the unified catalog; "
        "`outfits.jsonl` groups item IDs; `source/` contains original collages. "
        "Image paths are relative to `data/`. `seed/items.jsonl` and "
        "`seed/vectors.npy` align row-for-row for the Kiên Qdrant loader. "
        "Old Pinterest styles remain `unknown`; new styles/colors are manually assigned. "
        "Review `review_note` before training. A duplicate orange outfit was skipped.\n",
        encoding="utf-8")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--input-dir", type=Path,
                    help="directory holding -21.webp through -39.webp and -17(1).webp")
    ap.add_argument("--refresh", action="store_true",
                    help="re-cut the existing December batch from saved original collages")
    args = ap.parse_args()
    if not args.refresh:
        if args.input_dir is None:
            ap.error("--input-dir is required for the first append")
        input_dir = args.input_dir.expanduser().resolve()
        duplicate = input_dir / "-17(1).webp"
        earlier = BASE / "source/outfit_016.webp"
        if not duplicate.is_file() or hashlib.sha256(duplicate.read_bytes()).digest() != hashlib.sha256(earlier.read_bytes()).digest():
            raise ValueError("The supplied -17(1).webp differs from the existing outfit; review first")
    workspace = Path(tempfile.mkdtemp(prefix=".all_outfits_work_", dir=DATA))
    stage = workspace / "all_outfits"
    temporary_zip = workspace / "all_outfits.zip"
    previous = DATA / ".all_outfits_previous"
    if previous.exists():
        raise ValueError(f"Move this unfinished backup before continuing: {previous}")
    try:
        shutil.copytree(BASE, stage, ignore=shutil.ignore_patterns(".DS_Store"))
        items = read_jsonl(stage / "items.jsonl")
        groups = read_jsonl(stage / "outfits.jsonl")
        old_vectors = np.load(stage / "seed/vectors.npy")
        if args.refresh:
            rejected = {item["id"] for item in items if item.get("item_code") == "socks_009"
                        and item["outfit_id"] == "outfit_035"}
            for item in items:
                if item["id"] in rejected:
                    (stage / "items" / Path(item["image"]).name).unlink()
            items = [item for item in items if item["id"] not in rejected]
            for group in groups:
                group["item_ids"] = [id for id in group["item_ids"] if id not in rejected]
            added = refresh_items(stage, items, groups)
            if len(added) != len(items) - 264:
                raise ValueError("Unexpected December batch size or ordering")
            vectors = np.concatenate((old_vectors[:264], embed(stage, added)), axis=0)
        else:
            added = add_items(stage, input_dir, items, groups)
            vectors = np.concatenate((old_vectors, embed(stage, added)), axis=0)
            items.extend(added)
        write_metadata(stage, items, groups, vectors)
        with zipfile.ZipFile(temporary_zip, "w", compression=zipfile.ZIP_DEFLATED,
                             compresslevel=6) as z:
            for path in sorted(stage.rglob("*")):
                if path.is_file():
                    z.write(path, Path("all_outfits") / path.relative_to(stage))
        with zipfile.ZipFile(temporary_zip) as z:
            if z.testzip():
                raise ValueError("Archive integrity check failed")
        BASE.rename(previous)
        try:
            stage.rename(BASE)
            os.replace(temporary_zip, DATA / "all_outfits.zip")
        except Exception:
            if BASE.exists():
                shutil.rmtree(BASE)
            previous.rename(BASE)
            raise
        shutil.rmtree(previous)
        print(f"{'Refreshed' if args.refresh else 'Added'} {len(added)} items from {len(BOXES)} unique collages; "
              f"now {len(items)} items in {len(groups)} outfits")
    finally:
        shutil.rmtree(workspace, ignore_errors=True)


if __name__ == "__main__":
    main()

