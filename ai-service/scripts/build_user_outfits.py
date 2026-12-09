"""Extract faithful, rectangular item crops from the user's 19 outfit collages.

Coordinates below are measured on a 675 x 1200 reference image and scaled to
the actual source resolution. Run from anywhere with Python and Pillow:
    python3 ai-service/scripts/build_user_outfits.py
"""

import shutil
import argparse
import csv
import hashlib
import html
import json
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image


ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "experiments/dataset-builds/user_outfits"
SOURCE = BASE / "source"
ITEMS = BASE / "items"

# Each row: category, main colour, (left, top, right, bottom).
# A pair (shoes, earrings, socks) is one item. Props such as drinks, phones,
# headphones, books, perfume and people are deliberately excluded.
BOXES = {
    2: [
        ("top", "charcoal", (31, 167, 408, 513)),
        ("glasses", "brown", (404, 218, 589, 299)),
        ("skirt", "mauve", (59, 518, 424, 973)),
        ("bag", "mauve", (373, 447, 614, 713)),
        ("wallet", "sage", (437, 699, 598, 821)),
        ("shoes", "black", (418, 844, 602, 1071)),
    ],
    3: [
        ("earrings", "silver", (68, 76, 346, 222)),
        ("top", "beige", (16, 246, 383, 513)),
        ("bracelet", "brown", (405, 305, 560, 515)),
        ("pants", "olive", (48, 520, 319, 1105)),
        ("watch", "silver", (323, 513, 407, 824)),
        ("bag", "black", (405, 505, 676, 859)),
        ("boots", "black", (344, 893, 602, 1098)),
    ],
    4: [
        ("top", "black", (32, 100, 380, 432)),
        ("pants", "black", (40, 441, 379, 1009)),
        ("bag", "black", (381, 132, 640, 651)),
        ("shoes", "white", (119, 1004, 342, 1193)),
    ],
    5: [
        ("top", "charcoal", (5, 102, 440, 500)),
        ("beanie", "slate", (460, 13, 704, 263)),
        ("ring", "silver", (493, 301, 650, 391)),
        ("glasses", "black", (373, 535, 475, 692)),
        ("pants", "charcoal", (20, 500, 414, 1179)),
        ("shoes", "gray", (333, 1030, 649, 1268)),
    ],
    6: [
        ("sweater", "charcoal", (52, 125, 430, 616)),
        ("glasses", "black", (356, 176, 529, 236)),
        ("watch", "silver", (407, 253, 506, 410)),
        ("pants", "black", (61, 660, 416, 1181)),
        ("scarf", "gray", (372, 616, 641, 937)),
        ("shoes", "black", (401, 944, 589, 1162)),
    ],
    7: [
        ("sweater", "brown", (42, 33, 532, 497)),
        ("watch", "black", (540, 117, 603, 284)),
        ("pants", "charcoal", (88, 414, 445, 1014)),
        ("bag", "black", (492, 341, 675, 681)),
        ("boots", "brown", (173, 1011, 410, 1250)),
    ],
    8: [
        ("top", "butter yellow", (5, 34, 459, 449)),
        ("hat", "olive", (465, 27, 664, 171)),
        ("earrings", "silver", (498, 186, 597, 300)),
        ("necklace", "silver", (478, 306, 648, 539)),
        ("pants", "olive", (30, 480, 412, 1184)),
        ("bag", "brown", (395, 538, 659, 832)),
        ("socks", "cream", (424, 823, 554, 1029)),
        ("shoes", "brown", (404, 1028, 666, 1174)),
    ],
    9: [
        ("top", "navy", (14, 79, 446, 459)),
        ("glasses", "black", (382, 73, 615, 165)),
        ("watch", "silver", (415, 390, 530, 552)),
        ("ring", "silver", (524, 388, 653, 547)),
        ("pants", "navy", (24, 473, 411, 1178)),
        ("bag", "black", (410, 574, 689, 869)),
        ("shoes", "black", (414, 871, 668, 1175)),
    ],
    10: [
        ("top", "navy", (85, 153, 410, 537)),
        ("bag", "floral brown", (449, 315, 651, 618)),
        ("skirt", "olive", (56, 540, 449, 875)),
        ("socks", "cream floral", (418, 935, 678, 1176)),
        ("shoes", "black", (154, 908, 355, 1160)),
    ],
    11: [
        ("necklace", "brown", (270, 81, 400, 251)),
        ("top", "black", (222, 145, 444, 506)),
        ("ring", "brown", (49, 444, 186, 666)),
        ("bag", "black", (436, 330, 665, 564)),
        ("skirt", "brown", (196, 503, 496, 905)),
        ("shoes", "black", (93, 946, 392, 1126)),
    ],
    12: [
        ("earrings", "silver", (24, 21, 277, 290)),
        ("top", "brown striped", (303, 57, 652, 443)),
        ("bag", "dark brown", (20, 306, 290, 651)),
        ("pants", "dark indigo", (267, 484, 664, 1178)),
        ("socks", "cream patterned", (41, 681, 243, 934)),
        ("shoes", "burgundy", (43, 965, 251, 1196)),
    ],
    13: [
        ("top", "black", (84, 41, 505, 460)),
        ("bag", "navy", (480, 246, 724, 555)),
        ("shorts", "denim blue", (5, 457, 512, 784)),
        ("socks", "black", (32, 802, 331, 1190)),
        ("shoes", "white", (308, 811, 622, 1075)),
    ],
    14: [
        ("top", "navy", (39, 205, 411, 492)),
        ("glasses", "black", (360, 232, 649, 357)),
        ("pants", "gray", (40, 522, 415, 1027)),
        ("shoes", "cream", (404, 941, 658, 1184)),
    ],
    15: [
        ("glasses", "black", (28, 101, 241, 183)),
        ("top", "light gray", (198, 96, 654, 447)),
        ("bag", "olive", (18, 212, 269, 638)),
        ("shorts", "slate", (213, 439, 662, 818)),
        ("bracelet", "silver green", (16, 643, 210, 792)),
        ("earrings", "silver green", (521, 806, 633, 918)),
        ("socks", "cream", (315, 861, 557, 1124)),
        ("shoes", "cream navy", (22, 829, 305, 1188)),
    ],
    16: [
        ("sunglasses", "black", (23, 76, 241, 166)),
        ("top", "yellow", (94, 94, 615, 513)),
        ("hat", "black", (451, 24, 667, 130)),
        ("necklace", "silver", (39, 301, 185, 528)),
        ("watch", "silver", (536, 343, 626, 531)),
        ("bracelet", "silver", (47, 540, 163, 668)),
        ("shorts", "black striped", (132, 513, 562, 943)),
        ("belt", "black", (339, 527, 563, 648)),
        ("socks", "white", (25, 739, 208, 1029)),
        ("loafers", "black", (54, 1021, 489, 1198)),
    ],
    17: [
        ("top", "orange", (123, 43, 548, 460)),
        ("shorts", "blue", (184, 530, 498, 794)),
        ("socks", "cream red", (29, 532, 227, 917)),
        ("shoes", "cream blue", (199, 890, 507, 1138)),
    ],
    18: [
        ("top", "navy", (60, 90, 552, 587)),
        ("necklace", "multicolor", (477, 270, 657, 503)),
        ("shorts", "denim blue", (68, 560, 563, 1129)),
        ("ring", "silver", (479, 580, 633, 766)),
        ("watch", "blue", (534, 742, 666, 930)),
        ("bracelet", "silver", (380, 1058, 641, 1144)),
    ],
    19: [
        ("top", "gray plaid", (245, 67, 711, 553)),
        ("shorts", "light denim", (5, 524, 475, 972)),
        ("bracelet", "black", (446, 577, 636, 756)),
        ("bag", "black", (0, 982, 393, 1304)),
        ("shoes", "black", (281, 940, 716, 1240)),
    ],
    20: [
        ("top", "white", (12, 136, 305, 547)),
        ("top", "brown plaid", (254, 123, 710, 467)),
        ("pants", "denim blue", (34, 559, 362, 1081)),
        ("bracelet", "brown", (346, 517, 638, 760)),
        ("ring", "silver", (345, 709, 482, 886)),
        ("shoes", "forest green", (345, 960, 615, 1158)),
    ],
}

STYLE = {
    2: "soft vintage casual", 3: "minimal vintage", 4: "monochrome streetwear",
    5: "grunge streetwear", 6: "minimal dark academia", 7: "minimal dark academia",
    8: "earth tone vintage", 9: "minimal streetwear", 10: "coquette casual",
    11: "vintage feminine", 12: "vintage casual", 13: "streetwear casual",
    14: "graphic streetwear", 15: "minimal casual", 16: "vintage streetwear",
    17: "retro sportswear", 18: "y2k streetwear", 19: "grunge streetwear",
    20: "layered vintage streetwear",
}

CATEGORY_TYPE = {
    "top": "upper", "sweater": "upper", "jacket": "upper",
    "pants": "lower", "shorts": "lower", "skirt": "lower",
    "shoes": "accessory", "boots": "accessory", "loafers": "accessory",
    "bag": "accessory", "wallet": "accessory", "glasses": "accessory",
    "sunglasses": "accessory", "watch": "accessory", "ring": "accessory",
    "bracelet": "accessory", "necklace": "accessory", "earrings": "accessory",
    "hat": "accessory", "beanie": "accessory", "scarf": "accessory",
    "socks": "accessory", "belt": "accessory", "hair_ribbon": "accessory",
}

REVIEW = {
    (5, "pants"): "shoe touches the trouser edge in the collage",
    (6, "sweater"): "a layered shirt is visible under the sweater",
    (16, "socks"): "shorts overlap part of the sock crop",
    (19, "bag"): "bag strap lies close to the shoes",
    (19, "shoes"): "one shoe is partly obscured by the adjacent bag",
}


def isolate(image, background, category, color):
    """Remove flat collage background and disconnected neighboring objects.

    Component selection is deterministic and keeps at most two large pieces for
    paired items. Pale items get a lower threshold to retain their edges.
    """
    small = image.resize((max(1, image.width // 2), max(1, image.height // 2)))
    pixels = np.asarray(small, dtype=np.int16)
    delta = np.max(np.abs(pixels - background), axis=2)
    threshold = 9 if any(c in color for c in ("white", "cream", "light gray", "silver")) else 17
    foreground = delta > threshold
    h, w = foreground.shape
    seen = np.zeros((h, w), dtype=np.uint8)
    components = []
    for y in range(h):
        for x in range(w):
            if not foreground[y, x] or seen[y, x]:
                continue
            seen[y, x] = 1
            stack = [y * w + x]
            component = []
            while stack:
                pos = stack.pop()
                component.append(pos)
                cy, cx = divmod(pos, w)
                for nx, ny in ((cx-1,cy),(cx+1,cy),(cx,cy-1),(cx,cy+1)):
                    if 0 <= nx < w and 0 <= ny < h and foreground[ny, nx] and not seen[ny, nx]:
                        seen[ny, nx] = 1
                        stack.append(ny*w+nx)
            if len(component) >= 12:
                components.append(component)
    components.sort(key=len, reverse=True)
    if not components:
        return image.convert("RGBA")
    count = 2 if category in ("shoes", "boots", "loafers", "earrings", "socks") else 1
    size_limit = len(components[0]) * (0.05 if count == 2 else 0.12)
    selected = [c for c in components[:count] if len(c) >= size_limit]
    mask = np.zeros((h*w,), dtype=np.uint8)
    for component in selected:
        mask[component] = 255
    alpha = Image.fromarray(mask.reshape((h,w))).resize(image.size, Image.Resampling.BILINEAR)
    out = image.convert("RGBA")
    out.putalpha(alpha)
    return out


def build():
    ITEMS.mkdir(parents=True, exist_ok=True)
    SOURCE.mkdir(exist_ok=True)
    counts = Counter()
    records = []
    outfits = []
    for number in range(2, 21):
        name = f"-{number}.webp"
        source = SOURCE / name
        shutil.copy2(ROOT / "data/user_outfits/source" / name, source)
        if not source.is_file():
            raise FileNotFoundError(source)
        with Image.open(source) as original:
            image = original.convert("RGB")
            width, height = image.size
            corners = np.asarray(image, dtype=np.uint8)
            background = np.median(np.array([corners[0,0], corners[0,-1],
                                              corners[0,width//2]]), axis=0)
            item_ids = []
            for category, color, box in BOXES[number]:
                x0, y0, x1, y1 = box
                coords = (max(0, round(x0 * width / 675)),
                          max(0, round(y0 * height / 1200)),
                          min(width, round(x1 * width / 675)),
                          min(height, round(y1 * height / 1200)))
                if coords[2] <= coords[0] or coords[3] <= coords[1]:
                    raise ValueError((source, category, coords))
                counts[category] += 1
                item_id = f"{category}_{counts[category]:03d}"
                filename = item_id + ".png"
                isolated = isolate(image.crop(coords), background, category, color)
                isolated.save(ITEMS / filename, optimize=True)
                item_ids.append(item_id)
                records.append({
                    "id": item_id, "image": f"user_outfits/items/{filename}",
                    "category": category, "category_type": CATEGORY_TYPE[category],
                    "color": color, "style": STYLE[number],
                    "attributes": [STYLE[number]],
                    "outfit_id": f"outfit_{number - 1:03d}",
                    "source_image": f"user_outfits/source/-{number}.webp",
                    "review_note": REVIEW.get((number, category), ""),
                    "bbox_xyxy": list(coords),
                })
            outfits.append({"outfit_id": f"outfit_{number - 1:03d}",
                            "source_image": f"user_outfits/source/-{number}.webp",
                            "style": STYLE[number], "item_ids": item_ids})
    fields = ["id", "image", "category", "category_type", "color", "style",
              "outfit_id", "source_image", "review_note", "bbox_xyxy"]
    with (BASE / "items.csv").open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows({k: json.dumps(r[k]) if k == "bbox_xyxy" else r[k]
                          for k in fields} for r in records)
    for name, rows in (("items.jsonl", records), ("outfits.jsonl", outfits)):
        (BASE / name).write_text("".join(json.dumps(r, ensure_ascii=False) + "\n"
                                          for r in rows), encoding="utf-8")
    gallery = ['<!doctype html><meta charset="utf-8"><title>Outfit dataset</title>',
               '<style>body{font:15px system-ui;background:#f5f5f4;margin:24px}'
               'section{margin:25px 0;padding:20px;background:white;border-radius:14px}'
               '.layout{display:flex;gap:16px;align-items:start;flex-wrap:wrap}'
               '.original{width:170px}.items{display:flex;gap:10px;flex-wrap:wrap;flex:1}'
               'figure{margin:0;width:130px}figure img{width:130px;height:170px;object-fit:contain;'
               'background:#eee}figcaption{font-size:12px}</style><h1>19 outfit collages và các item</h1>']
    by_id = {r["id"]: r for r in records}
    for outfit in outfits:
        gallery.append(f'<section><h2>{outfit["outfit_id"]} · {html.escape(outfit["style"])}</h2>'
                       f'<div class="layout"><a href="{html.escape(outfit["source_image"].split("user_outfits/")[1])}">'
                       f'<img class="original" src="{html.escape(outfit["source_image"].split("user_outfits/")[1])}"></a><div class="items">')
        for item_id in outfit["item_ids"]:
            r = by_id[item_id]
            path = html.escape(r["image"].split("user_outfits/")[1])
            gallery.append(f'<figure><a href="{path}"><img loading="lazy" src="{path}"></a>'
                           f'<figcaption>{item_id} · {html.escape(r["color"])}</figcaption></figure>')
        gallery.append('</div></div></section>')
    (BASE / "gallery.html").write_text("\n".join(gallery), encoding="utf-8")
    print(f"Saved {len(outfits)} outfits and {len(records)} item images in {BASE}")


def embed():
    """Create a separate Qdrant seed using the same CLIP weights as Kiên."""
    import torch
    import open_clip

    records = [json.loads(s) for s in (BASE / "items.jsonl").read_text(encoding="utf-8").splitlines()]
    seed = BASE / "seed"
    seed.mkdir(exist_ok=True)
    model, _, preprocess = open_clip.create_model_and_transforms(
        "ViT-B-32", pretrained="openai")
    device = "mps" if torch.backends.mps.is_available() else "cpu"
    model = model.to(device).eval()
    chunks = []
    with torch.no_grad():
        for start in range(0, len(records), 16):
            images = []
            for row in records[start:start + 16]:
                with Image.open(BASE.parent / row["image"]) as crop:
                    background = Image.new("RGB", crop.size, "white")
                    background.paste(crop, mask=crop.getchannel("A"))
                    images.append(preprocess(background))
            tensor = torch.stack(images).to(device)
            vectors = torch.nn.functional.normalize(model.encode_image(tensor).float(), dim=-1)
            chunks.append(vectors.cpu().numpy().astype(np.float16))
    vectors = np.concatenate(chunks)
    np.save(seed / "vectors.npy", vectors)
    items = []
    for row in records:
        item = dict(row)
        item["item_code"] = item["id"]
        item["id"] = int.from_bytes(hashlib.blake2b(item["item_code"].encode(),
                                                  digest_size=8).digest(), "big")
        items.append(item)
    (seed / "items.jsonl").write_text("".join(json.dumps(x, ensure_ascii=False) + "\n"
                                             for x in items), encoding="utf-8")
    (seed / "outfits.jsonl").write_bytes((BASE / "outfits.jsonl").read_bytes())
    (seed / "meta.json").write_text(json.dumps({"model": "ViT-B-32/openai",
                                                "vector_dim": int(vectors.shape[1]),
                                                "items": len(items), "outfits": 19}, indent=2))
    print(f"Created Qdrant seed: {vectors.shape} at {seed}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--embed", action="store_true", help="also create Kiên-compatible CLIP seed")
    args = parser.parse_args()
    build()
    if args.embed:
        embed()
