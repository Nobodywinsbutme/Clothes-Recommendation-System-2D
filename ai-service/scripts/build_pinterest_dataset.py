"""Download Pinterest Complete The Look collages and crop individual items.

Outputs a separate seed compatible with the Kiên branch's load_qdrant.py.
Run from the repository root, after downloading the source repo into data/raw/.
"""

import argparse
import csv
import hashlib
import html
import io
import json
import sys
import time
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "data/raw/pinterest-complete-the-look/datasets/raw_test.tsv"
DEST = ROOT / "data/pinterest-subset"


def read_outfits(path, limit):
    outfits = OrderedDict()
    with path.open(encoding="utf-8", newline="") as source:
        next(source)  # This file's header uses spaces; the data uses tabs.
        for row in csv.reader(source, delimiter="\t"):
            if len(row) != 6:
                continue
            sig, x, y, w, h, label = row
            if sig not in outfits and len(outfits) >= limit:
                break
            if len(sig) != 32 or any(c not in "0123456789abcdef" for c in sig):
                continue
            try:
                box = tuple(float(v) for v in (x, y, w, h))
            except ValueError:
                continue
            if min(box) < 0 or max(box) > 1 or box[0] + box[2] > 1.01 or box[1] + box[3] > 1.01:
                continue
            outfits.setdefault(sig, []).append((box, label))
    return outfits


def fetch(sig):
    url = f"https://i.pinimg.com/400x/{sig[:2]}/{sig[2:4]}/{sig[4:6]}/{sig}.jpg"
    for attempt in range(3):
        try:
            with urlopen(Request(url, headers={"User-Agent": "Mozilla/5.0"}), timeout=18) as response:
                data = response.read(2_000_000)
                if response.headers.get("Content-Type", "").startswith("image/"):
                    return data, url
        except (HTTPError, URLError, TimeoutError):
            time.sleep(attempt + 1)
    return None, url


def category_type(label):
    if label in {"Shirts & Tops", "Coats & Jackets", "Sweaters", "Activewear Tops"}:
        return "upper"
    if label in {"Pants", "Shorts", "Skirts"}:
        return "lower"
    if label in {"Dresses", "Jumpsuits & Rompers"}:
        return "full"
    return "accessory"


def create(outfits, dest, workers):
    from PIL import Image, UnidentifiedImageError

    img_dir = dest / "img"
    img_dir.mkdir(parents=True, exist_ok=True)
    records, groups, failures = [], [], []
    with ThreadPoolExecutor(max_workers=workers) as pool:
        jobs = {pool.submit(fetch, sig): sig for sig in outfits}
        downloaded = {sig: result for job in as_completed(jobs)
                      for sig in [jobs[job]] for result in [job.result()]}
    for sig, entries in outfits.items():
        raw, url = downloaded[sig]
        if raw is None:
            failures.append({"signature": sig, "url": url, "reason": "download failed"})
            continue
        try:
            collage = Image.open(io.BytesIO(raw)).convert("RGB")
        except (OSError, UnidentifiedImageError):
            failures.append({"signature": sig, "url": url, "reason": "invalid image"})
            continue
        collage.save(img_dir / f"{sig}.jpg", quality=90)
        item_ids = []
        for index, (box, label) in enumerate(entries):
            x, y, w, h = box
            crop_box = (round(x * collage.width), round(y * collage.height),
                        round((x + w) * collage.width), round((y + h) * collage.height))
            crop = collage.crop(crop_box)
            if crop.width < 9 or crop.height < 9:
                continue
            name = f"{sig}_{index:02d}.jpg"
            crop.save(img_dir / name, quality=91)
            # Remain exact when a JSON number passes through a JavaScript client.
            item_id = int.from_bytes(hashlib.sha256(name.encode()).digest()[:8], "big") & ((1 << 53) - 1)
            item_ids.append(item_id)
            records.append({
                "id": item_id,
                "image": f"pinterest-subset/img/{name}",
                "category": label,
                "category_type": category_type(label),
                "attributes": [],  # Source has no style, fabric or fit labels.
                "color": "unknown",  # Filled only when --embed runs CLIP color inference.
                "outfit_id": sig,
                "source_url": url,
            })
        if item_ids:
            groups.append({"id": sig, "item_ids": item_ids, "image": f"pinterest-subset/img/{sig}.jpg"})
    return records, groups, failures


def embed(records, dest, device, batch_size):
    import numpy as np
    import torch
    import open_clip
    from PIL import Image

    if device == "auto":
        device = "mps" if torch.backends.mps.is_available() else "cpu"
    model, _, preprocess = open_clip.create_model_and_transforms(
        "ViT-B-32", pretrained="openai", cache_dir=str(ROOT / "data/.cache/clip")
    )
    model = model.to(device).eval()
    tokenizer = open_clip.get_tokenizer("ViT-B-32")
    colors = ["black", "white", "gray", "beige", "brown", "red", "pink",
              "orange", "yellow", "green", "blue", "purple"]
    with torch.no_grad():
        texts = tokenizer([f"a photo of a {c} clothing item" for c in colors]).to(device)
        color_vectors = torch.nn.functional.normalize(model.encode_text(texts).float(), dim=-1)
        chunks = []
        for start in range(0, len(records), batch_size):
            batch = records[start:start + batch_size]
            images = [Image.open(ROOT / "data" / rec["image"]).convert("RGB") for rec in batch]
            tensor = torch.stack([preprocess(im) for im in images]).to(device)
            vectors = torch.nn.functional.normalize(model.encode_image(tensor).float(), dim=-1)
            chosen = (vectors @ color_vectors.T).argmax(dim=1).tolist()
            for rec, color in zip(batch, chosen):
                rec["color"] = colors[color]
            chunks.append(vectors.cpu().numpy().astype(np.float16))
    array = np.concatenate(chunks)
    np.save(dest / "seed/vectors.npy", array)
    return int(array.shape[1])


def write_gallery(dest, records, groups):
    by_id = {rec["id"]: rec for rec in records}
    cards = []
    for group in groups:
        sig = group["id"]
        tiles = "".join(
            f'<figure><img loading="lazy" src="img/{html.escape(Path(by_id[item_id]["image"]).name)}">'
            f'<figcaption>{html.escape(by_id[item_id]["category"])}</figcaption></figure>'
            for item_id in group["item_ids"] if item_id in by_id
        )
        cards.append(f'<section><h2>Outfit {html.escape(sig[:8])}</h2>'
                     f'<img class="look" src="img/{html.escape(sig)}.jpg"><div class="items">{tiles}</div></section>')
    page = ('<!doctype html><html lang="vi"><meta charset="utf-8">'
            '<title>Pinterest outfit sample</title><style>'
            'body{font:16px system-ui;background:#f5f3f0;color:#292522;margin:24px}'
            'section{background:white;margin:24px 0;padding:20px;border-radius:14px}'
            '.look{max-width:300px;max-height:380px;object-fit:contain}'
            '.items{display:flex;gap:12px;flex-wrap:wrap}figure{margin:0;width:140px}'
            'figure img{width:140px;height:140px;object-fit:contain;background:#fafafa}'
            'figcaption{font-size:13px;padding:4px}</style><h1>Outfits và từng món đã cắt</h1>'
            '<p>Ảnh lấy từ Pinterest Complete The Look. Chọn mẫu phù hợp trước khi dùng trong ứng dụng.</p>'
            + "".join(cards) + '</html>')
    (dest / "index.html").write_text(page, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=SOURCE)
    parser.add_argument("--out-dir", type=Path, default=DEST)
    parser.add_argument("--limit-outfits", type=int, default=30)
    parser.add_argument("--workers", type=int, default=5)
    parser.add_argument("--embed", action="store_true", help="compute Kiên-compatible CLIP vectors")
    parser.add_argument("--embed-only", action="store_true", help="embed existing cropped images without downloading again")
    parser.add_argument("--device", default="auto", choices=("auto", "mps", "cpu", "cuda"))
    parser.add_argument("--batch-size", type=int, default=16)
    args = parser.parse_args()
    if args.limit_outfits < 1 or args.workers < 1:
        parser.error("limit-outfits and workers must be positive")
    seed_dir = args.out_dir / "seed"
    if args.embed_only:
        if not (seed_dir / "items.jsonl").is_file():
            parser.error("No existing items.jsonl to embed")
        records = [json.loads(line) for line in (seed_dir / "items.jsonl").read_text(encoding="utf-8").splitlines() if line]
        groups = [json.loads(line) for line in (seed_dir / "outfits.jsonl").read_text(encoding="utf-8").splitlines() if line]
        failures = json.loads((seed_dir / "download_failures.json").read_text(encoding="utf-8"))
    else:
        if not args.source.is_file():
            parser.error(f"Source not found: {args.source}")
        outfits = read_outfits(args.source, args.limit_outfits)
        records, groups, failures = create(outfits, args.out_dir, args.workers)
    if not records:
        raise SystemExit("No images downloaded; seed was not created")
    seed_dir.mkdir(exist_ok=True)
    dim = embed(records, args.out_dir, args.device, args.batch_size) if args.embed or args.embed_only else None
    if dim is None:
        (seed_dir / "vectors.npy").unlink(missing_ok=True)
    (seed_dir / "items.jsonl").write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in records), encoding="utf-8")
    (seed_dir / "outfits.jsonl").write_text("".join(json.dumps(g) + "\n" for g in groups), encoding="utf-8")
    (seed_dir / "download_failures.json").write_text(json.dumps(failures, indent=2), encoding="utf-8")
    (seed_dir / "meta.json").write_text(json.dumps({"model": "ViT-B-32/openai" if dim else None,
        "count": len(records), "dim": dim, "outfits": len(groups), "source": "Pinterest Complete The Look test split"}, indent=2), encoding="utf-8")
    write_gallery(args.out_dir, records, groups)
    print(f"Saved {len(records)} items in {len(groups)} outfits; {len(failures)} image downloads failed")
    print(f"Seed: {seed_dir} | vectors: {'ready' if dim else 'run with --embed to create'}")


if __name__ == "__main__":
    main()
