"""Select optional pieces from a single ranked all_outfits search."""
from pathlib import Path

from .photo_review import approved

GROUPS = {
    "shoes": ["Shoes", "shoes", "boots", "loafers", "sandals"],
    "bag": ["Handbags", "bag"],
    "accessory": ["Jewelry", "watch", "Watches", "necklace", "earrings", "bracelet",
                  "ring", "glasses", "Sunglasses", "sunglasses", "hat", "Hats", "beanie"],
}
SLOTS = {category: slot for slot, categories in GROUPS.items() for category in categories}


def select_accessories(hits, garments, root, neutral, popularity):
    colors = {item["color"] for item in garments}
    used = {item["id"] for item in garments}
    best = {}
    for hit in hits:
        payload = hit.payload
        category = payload.get("category")
        slot = SLOTS.get(category)
        image = Path(payload.get("image") or "")
        if not slot or str(hit.id) in used or image.parts[:-1] != ("all_outfits", "items"):
            continue
        if not approved(image.name):
            continue
        path = (root / image.name).resolve()
        if not path.is_relative_to(root) or not path.is_file():
            continue
        color = payload.get("color", "")
        score = hit.score + (0.08 if color in colors else 0.04 if color in neutral else 0)
        score += 0.03 * popularity.get("item:" + str(hit.id), 0)
        if slot not in best or score > best[slot][0]:
            best[slot] = (score, {"id": str(hit.id), "slot": slot, "category": category,
                                  "color": color, "image": "img/" + image.name,
                                  "attributes": payload.get("attributes", [])})
    return [best[slot][1] for slot in GROUPS if slot in best]
