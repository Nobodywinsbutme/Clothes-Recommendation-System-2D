"""Append the nine distinct collages received after the 68-outfit dataset.

Usage: PYTHONPATH=data/.python-deps python3 ai-service/scripts/append_more_collages.py \
    --input-dir /path/to/downloaded/webp

All rectangles use the source image's native pixel coordinates. One pair or
coordinated jewelry set is a single item. Props, headphones and watermarks are
excluded. Existing item order and embeddings are preserved.
"""

import argparse
import hashlib
import json
import os
import shutil
import tempfile
import zipfile
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image

from append_user_collages import BASE, DATA, embed, read_jsonl, write_metadata
from build_user_outfits import isolate


# (source filename, expected dimensions, style, [(category, color, box, note)])
COLLAGES = [
    ("-41.webp", (445, 792), "romantic feminine", [
        ("dress", "sage green", (38, 191, 238, 553), ""),
        ("cardigan", "white", (207, 69, 408, 291), "cropped bolero"),
        ("bag", "dark brown", (209, 209, 389, 427), ""),
        ("boots", "dark brown", (239, 425, 373, 701), "one boot is behind the other"),
        ("earrings", "gold", (139, 555, 234, 610), "one pair"),
        ("necklace", "gold", (320, 440, 415, 647), "heart pendant"),
    ]),
    ("-42.webp", (675, 1200), "romantic feminine", [
        ("top", "butter yellow", (269, 13, 651, 373), ""),
        ("necklace", "pink floral", (51, 61, 301, 319), "coordinated necklace and earrings in one set"),
        ("bracelet", "pink gold", (78, 313, 278, 556), ""),
        ("bag", "yellow floral", (17, 563, 342, 856), ""),
        ("pants", "denim blue", (351, 419, 579, 1091), "flared jeans"),
        ("shoes", "cream", (57, 904, 345, 1130), "one pair"),
    ]),
    ("-43.webp", (675, 1200), "preppy streetwear", [
        ("beanie", "dark brown", (164, 39, 312, 151), ""),
        ("cardigan", "dark brown", (60, 156, 424, 552), "white shirt and tie layered underneath"),
        ("glasses", "black", (478, 90, 620, 148), ""),
        ("belt", "brown gold", (457, 506, 627, 624), ""),
        ("necklace", "gold", (399, 600, 511, 852), ""),
        ("necklace", "gold", (522, 637, 657, 789), ""),
        ("pants", "dark indigo", (86, 562, 414, 1142), "sneaker overlaps right trouser hem"),
        ("socks", "white", (494, 797, 601, 958), "lower part is hidden by sneakers"),
        ("shoes", "brown gray", (313, 937, 675, 1200), "pair touches right and lower edges"),
    ]),
    ("-44.webp", (675, 1200), "y2k casual", [
        ("top", "white polka dot", (121, 138, 327, 524), "halter top"),
        ("glasses", "black", (351, 89, 626, 171), ""),
        ("bracelet", "multicolor", (339, 196, 474, 347), ""),
        ("bag", "black", (415, 247, 656, 622), ""),
        ("pants", "dark indigo", (55, 528, 412, 1163), "balloon jeans"),
        ("shoes", "cream black", (455, 636, 669, 1119), "one pair"),
    ]),
    ("-45.webp", (671, 1192), "urban casual", [
        ("top", "charcoal denim", (248, 207, 660, 553), "short sleeve denim shirt"),
        ("ring", "silver", (67, 333, 150, 386), ""),
        ("ring", "silver", (131, 396, 236, 455), ""),
        ("ring", "silver", (204, 479, 295, 532), ""),
        ("watch", "silver brown", (65, 481, 149, 626), ""),
        ("belt", "dark brown", (167, 558, 327, 634), ""),
        ("bag", "dark brown", (44, 653, 328, 812), "messenger bag"),
        ("pants", "khaki", (323, 568, 594, 1083), "wide leg trousers"),
        ("shoes", "brown patterned", (65, 1049, 294, 1149), "pair partly overlapped"),
    ]),
    ("-46.webp", (675, 1200), "alternative streetwear", [
        ("top", "black", (12, 115, 505, 489), "layered graphic sleeves"),
        ("watch", "silver", (451, 99, 623, 361), ""),
        ("pants", "khaki", (73, 490, 408, 1143), "wide leg trousers"),
        ("shoes", "multicolor", (391, 386, 653, 725), "printed pair"),
    ]),
    ("-47.webp", (675, 1200), "grunge streetwear", [
        ("jacket", "olive", (0, 81, 413, 488), ""),
        ("beanie", "olive", (440, 67, 675, 336), ""),
        ("belt", "black silver", (408, 440, 668, 515), ""),
        ("pants", "black pink", (4, 545, 400, 1149), "pink graphic print"),
        ("bag", "olive", (421, 782, 646, 1155), "star messenger bag"),
    ]),
    ("-48.webp", (736, 1308), "sporty retro", [
        ("top", "white", (125, 51, 371, 545), "tank top"),
        ("beanie", "navy red", (450, 18, 644, 197), "Union Jack pattern"),
        ("wallet", "navy", (414, 199, 609, 366), ""),
        ("watch", "red", (602, 261, 734, 478), ""),
        ("scarf", "navy red cream", (453, 391, 648, 692), ""),
        ("pants", "white", (44, 569, 481, 1308), "wide leg athletic trousers"),
        ("shoes", "navy cream", (421, 832, 713, 1287), "one pair"),
    ]),
    ("28_09.webp", (675, 1200), "retro casual", [
        ("sunglasses", "brown", (87, 64, 288, 130), ""),
        ("jacket", "light blue", (48, 176, 372, 508), "track jacket"),
        ("watch", "brown silver", (383, 119, 469, 326), ""),
        ("ring", "silver", (389, 389, 599, 608), "one ring retained from the four pictured"),
        ("pants", "dark indigo", (86, 505, 344, 955), "balloon jeans"),
        ("bag", "burgundy", (382, 618, 647, 960), ""),
        ("loafers", "burgundy", (116, 983, 388, 1143), "one pair"),
    ]),
]


def clean_overlap(crop, filename, category, box):
    """Remove adjacent items where two source objects occupy the same box."""
    if (filename, category) not in {("-41.webp", "boots"), ("-48.webp", "shoes")}:
        return crop
    rgba = np.array(crop)
    yy, xx = np.indices(rgba.shape[:2])
    x, y = xx + box[0], yy + box[1]
    if filename == "-41.webp":
        rgba[(x > 344) & (y < 620), 3] = 0  # necklace beside the boots
    else:
        rgba[(x < 490) & (y < 1005), 3] = 0  # white trousers beside shoes
    return Image.fromarray(rgba)


def append(stage, input_dir, items, groups):
    counters = Counter()
    for item in items:
        prefix, sep, suffix = item.get("item_code", "").rpartition("_")
        if sep and suffix.isdigit():
            counters[prefix] = max(counters[prefix], int(suffix))
    known_hashes = {hashlib.sha256(p.read_bytes()).digest() for p in (stage / "source").iterdir() if p.is_file()}
    used_ids = {i["id"] for i in items}
    outfit_numbers = [int(g["outfit_id"].split("_")[-1]) for g in groups
                      if g["outfit_id"].startswith("outfit_") and
                      g["outfit_id"].split("_")[-1].isdigit()]
    next_number = max(outfit_numbers) + 1
    added = []
    for filename, dimensions, style, boxes in COLLAGES:
        source = input_dir / filename
        if not source.is_file():
            raise FileNotFoundError(source)
        digest = hashlib.sha256(source.read_bytes()).digest()
        if digest in known_hashes:
            raise ValueError(f"Source already present or duplicated: {filename}")
        known_hashes.add(digest)
        outfit_id = f"outfit_{next_number:03d}"
        next_number += 1
        source_name = outfit_id + ".webp"
        shutil.copy2(source, stage / "source" / source_name)
        item_ids = []
        with Image.open(source) as image:
            if image.size != dimensions:
                raise ValueError(f"Unexpected dimensions of {filename}: {image.size}")
            original = image.convert("RGB")
            pixels = np.asarray(original)
            bg = np.median([pixels[0, 0], pixels[0, -1], pixels[0, dimensions[0] // 2]], axis=0)
            for category, color, box, note in boxes:
                left, top, right, bottom = box
                if not (0 <= left < right <= dimensions[0] and 0 <= top < bottom <= dimensions[1]):
                    raise ValueError(f"Invalid box in {filename}: {box}")
                counters[category] += 1
                code = f"{category}_{counters[category]:03d}"
                item_id = int.from_bytes(hashlib.blake2b(code.encode(), digest_size=8).digest(), "big")
                if item_id in used_ids or (stage / "items" / f"{code}.png").exists():
                    raise ValueError(f"Duplicate item code or id: {code}")
                used_ids.add(item_id)
                crop = isolate(original.crop(box), bg, category, color)
                crop = clean_overlap(crop, filename, category, box)
                crop.save(stage / "items" / f"{code}.png", optimize=True)
                item_ids.append(item_id)
                added.append({
                    "id": item_id, "item_code": code,
                    "image": f"all_outfits/items/{code}.png", "category": category,
                    "category_type": ("full" if category == "dress" else
                                      "upper" if category in {"top", "cardigan", "jacket"} else
                                      "lower" if category in {"pants", "skirt", "shorts"} else "accessory"),
                    "color": color, "style": style, "attributes": [style],
                    "outfit_id": outfit_id, "source_image": f"all_outfits/source/{source_name}",
                    "dataset": "user_collages", "review_note": note, "bbox_xyxy": list(box),
                })
        groups.append({"outfit_id": outfit_id, "dataset": "user_collages",
                       "source_image": f"all_outfits/source/{source_name}",
                       "style": style, "item_ids": item_ids})
    return added


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input-dir", required=True, type=Path)
    args = parser.parse_args()
    input_dir = args.input_dir.expanduser().resolve()
    # Both repeats are recognized before any files are changed.
    duplicates = [input_dir / "-17(2).webp", input_dir / "-44(1).webp"]
    for path in duplicates:
        if not path.is_file():
            raise FileNotFoundError(path)
    if duplicates[0].read_bytes() != (BASE / "source/outfit_016.webp").read_bytes():
        raise ValueError("Orange collage differs from the existing original")
    if duplicates[1].read_bytes() != (input_dir / "-44.webp").read_bytes():
        raise ValueError("The two polka-dot collages differ; review them first")
    workspace = Path(tempfile.mkdtemp(prefix=".all_outfits_work_", dir=DATA))
    stage = workspace / "all_outfits"
    temporary_zip = workspace / "all_outfits.zip"
    previous = DATA / ".all_outfits_previous"
    if previous.exists():
        raise ValueError(f"Unfinished backup: {previous}")
    try:
        shutil.copytree(BASE, stage, ignore=shutil.ignore_patterns(".DS_Store"))
        items = read_jsonl(stage / "items.jsonl")
        groups = read_jsonl(stage / "outfits.jsonl")
        old_vectors = np.load(stage / "seed/vectors.npy")
        if len(old_vectors) != len(items):
            raise ValueError("Existing seed vector count does not match items")
        added = append(stage, input_dir, items, groups)
        vectors = np.concatenate((old_vectors, embed(stage, added)), axis=0)
        items.extend(added)
        write_metadata(stage, items, groups, vectors)
        meta_path = stage / "seed/meta.json"
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        meta["duplicate_sources_skipped"] = ["-17(2).webp", "-44(1).webp"]
        meta_path.write_text(json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8")
        with zipfile.ZipFile(temporary_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
            for path in sorted(stage.rglob("*")):
                if path.is_file():
                    archive.write(path, Path("all_outfits") / path.relative_to(stage))
        with zipfile.ZipFile(temporary_zip) as archive:
            if archive.testzip():
                raise ValueError("ZIP integrity check failed")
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
        print(f"Added {len(added)} items from {len(COLLAGES)} unique collages; "
              f"now {len(items)} items in {len(groups)} outfits")
    finally:
        shutil.rmtree(workspace, ignore_errors=True)


if __name__ == "__main__":
    main()
