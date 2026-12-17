"""Retrieve DeepFashion candidates and rank compatible outfits."""
import os
import random
from collections import Counter
from itertools import product
from pathlib import Path

import numpy as np
from fastapi import HTTPException
from qdrant_client import models

from . import config
from .photo_review import approved
from .accessories import SLOTS, select_accessories

DATA_DIR = Path(__file__).resolve().parents[2] / "data"
IMAGE_ROOT = Path(os.getenv("CATALOG_IMAGE_DIR", DATA_DIR / (
    "all_outfits/items" if config.COLLECTION == "all_outfits" else "img"
))).resolve()
TOPS = "Blouse Button-Down Tank Top Tee Sweater Flannel Hoodie Henley Jersey Turtleneck Halter".split()
PANTS = "Jeans Chinos Shorts Joggers Sweatpants Jeggings Cutoffs Sweatshorts Leggings Culottes Gauchos Jodhpurs Capris".split()
NEUTRAL = {"black", "white", "gray", "beige", "brown"}
PALETTES = {"Light neutrals": {"white", "beige"}, "Dark neutrals": {"black", "gray", "brown"},
            "Warm tones": {"red", "orange", "yellow", "pink"}, "Cool tones": {"blue", "green", "purple"}}
CUES = {"Fitted": {"slim", "fitted", "skinny"}, "Loose and comfortable": {"loose", "oversized", "relaxed"},
        "Solid": {"solid"}, "Stripes": {"stripe", "striped"}, "Plaid": {"plaid", "check"}, "Floral": {"floral"},
        "Graphic": {"graphic", "print"}, "Other print": {"printed", "print"}, "Knit texture": {"knit"},
        "Long sleeves": {"long sleeve"}, "Sleeveless": {"sleeveless"}, "Regular": {"regular"}}
AVOID = {"Sleeveless tops": {"sleeveless", "tank", "halter"}, "Cropped tops": {"crop", "cropped"},
         "Short bottoms": {"shorts", "cutoffs", "sweatshorts", "mini"}, "Tight-fitting clothes": {"slim", "fitted", "skinny", "bodycon"},
         "Sheer fabric": {"sheer", "mesh", "transparent"}}


def first(answers, key):
    return next(iter(answers.get(key, [])), "")


CONTEXT = {
    "Work": {"tailored", "formal", "blazer", "blouse", "button-down", "chinos"},
    "School": {"casual", "jeans", "tee", "hoodie"},
    "Street / casual outing": {"streetwear", "casual", "denim", "jeans", "tee"},
    "Party": {"party", "sequin", "metallic"}, "Date": {"romantic", "lace", "floral"},
    "Simple and easy to wear": {"casual", "basic", "solid"},
    "Elegant": {"elegant", "tailored", "satin"}, "Active": {"sporty", "athletic", "joggers"},
    "Edgy": {"edgy", "leather", "distressed"}, "Soft / gentle": {"soft", "pastel", "floral"},
    "More formal": {"formal", "tailored"}, "More casual": {"casual", "denim"},
    "More covered": {"long sleeve", "maxi"}, "More relaxed": {"loose", "relaxed"},
}


def preference_matches(key, value, tags, color):
    if not value or value in {"No preference", "Keep current type"}:
        return False
    if key == "palette":
        return color in PALETTES.get(value, set())
    if key == "catalogColor":
        return color == value
    return bool(tags & (CUES.get(value, set()) | CONTEXT.get(value, set()) | {value.lower()}))


def feedback_slot(f, old):
    if "dress" in old:
        return "dress"
    scope = first(f, "scope")
    if scope:
        return {"Top": "top", "Bottom": "bottom"}.get(scope)
    for key in ("reason", "combination", "detail"):
        choice = first(f, key)
        if choice in {"Top style", "Change the top", "Top"}:
            return "top"
        if choice in {"Bottom / dress style", "Change the bottom / dress", "Bottom / dress"}:
            return "bottom"
    return {"Keep the top": "bottom", "Keep the trousers / skirt": "top"}.get(first(f, "keep"))


def personal_history(records):
    penalties, directions, banned = Counter(), Counter(), set()
    for record in records:
        old = {item["slot"]: item for item in record["items"] if "slot" in item}
        f = record["feedback"]
        slot = feedback_slot(f, old)
        if slot in old:
            penalties[str(old[slot]["id"])] -= 3
        else:
            banned.add(record["pair"])
        for key in ("fit", "pattern", "material", "catalogColor", "palette", "style", "sleeves",
                    "length", "occasionAdjustment", "topType", "bottomType", "trousers"):
            value = first(f, key)
            if value and value != "No preference":
                directions[slot, key, value] += 1
    return penalties, directions, banned


def candidates(q, clip, vector, slot, categories, answers, excluded, popularity, penalties, directions):
    """Lấy tối đa 300 ứng viên; dùng mô tả bốn món đầu để tính cosine và giữ 48 món."""
    if config.COLLECTION == "all_outfits":
        # Keep the requested subtype in the CLIP prompt; the catalog labels are broader.
        if slot == "top":
            if categories == ["Sweater"]:
                categories = ["sweater", "cardigan"]
            elif categories == TOPS:
                categories = ["top", "Shirts & Tops", "sweater", "cardigan"]
            else:
                categories = ["top", "Shirts & Tops"]
        elif slot == "dress":
            categories = ["dress", "Dresses"]
        elif categories == ["Skirt"]:
            categories = ["skirt", "Skirts"]
        elif categories == ["Shorts"]:
            categories = ["shorts", "Shorts"]
        else:
            categories = ["pants", "Pants"]
    filt = models.Filter(must=[models.FieldCondition(key="category", match=models.MatchAny(any=categories))])
    hits = q.query_points(config.COLLECTION, query=vector, query_filter=filt, limit=300, with_vectors=True).points
    found = []
    for h in hits:
        p = h.payload
        if str(h.id) in excluded:
            continue
        image = Path(p["image"])
        # Both catalogs expose photos through the backend's /api/catalog/img/ route.
        if config.COLLECTION == "all_outfits":
            if not approved(p["image"]):
                continue
            if len(image.parts) != 3 or image.parts[:2] != ("all_outfits", "items"):
                continue
            image = Path("img") / image.name
        if not image.parts or image.parts[0] != "img":
            continue
        path = (IMAGE_ROOT / Path(*image.parts[1:])).resolve()
        if not path.is_relative_to(IMAGE_ROOT) or not path.is_file():
            continue
        tags = {str(t).lower() for t in [p["category"], *p.get("attributes", [])]}
        tags.update(str(p[k]).lower() for k in ("style", "occasion") if p.get(k))
        if any(tags & AVOID.get(rule, set()) for rule in answers.get("avoids", [])):
            continue
        color = p.get("color", "")
        def match(key):
            return preference_matches(key, first(answers, key), tags, color)
        # Q tối đa 9. Câu hỏi riêng của một vị trí chỉ được tính một lần.
        slot_keys = ("sleeves", "topType") if slot == "top" else ("length", "dressLength", "bottomType", "trouserType", "trouserCategory", "trousers")
        questionnaire = (int(match("occasion") or match("occasionAdjustment")) + match("style")
                         + 2 * match("fit") + 2 * match("pattern") + match("material")
                         + (match("palette") or match("catalogColor")) + any(match(k) for k in slot_keys))
        personal = penalties[str(h.id)] + sum(
            count for (target, key, value), count in directions.items()
            if target in (None, slot) and preference_matches(key, value, tags, color))
        base = questionnaire + personal + random.random() * .7 + .3 * popularity.get("item:" + str(h.id), 0)
        item = {"id": str(h.id), "slot": slot, "category": p["category"], "color": color,
                "image": image.as_posix(), "attributes": sorted(tags)}
        found.append((base, item, h.vector))
    if not found:
        raise HTTPException(422, f"No matching {slot} with an available photo. Try changing your preferences.")
    found.sort(key=lambda row: row[0], reverse=True)
    descriptions = ["a fashion photo of " + " ".join([item["color"], item["category"], *item["attributes"]])
                    for _, item, _ in found[:4]]
    query = clip.encode_texts(descriptions).mean(dim=0).cpu().numpy()
    query = query / max(np.linalg.norm(query), 1e-12)
    ranked = []
    for base, item, image_vector in found:
        cosine = float(np.dot(query, image_vector) / max(np.linalg.norm(image_vector), 1e-12))
        ranked.append((cosine, base, item))
    ranked.sort(key=lambda row: row[0], reverse=True)
    return [(base + cosine, item) for cosine, base, item in ranked[:48]]


def recommend(q, clip, request):
    """Tạo danh sách ứng viên cho từng vị trí (áo, quần/váy hoặc đầm) rồi chọn bộ có tổng điểm cao nhất."""
    a = request["answers"]
    f = request.get("feedback") or {}
    old = {i["slot"]: i for i in request.get("previous", [])}
    layout = first(a, "layout")
    dress = layout == "Dress" or "dress" in old
    slots = {"dress": ["Dress"]} if dress else {"top": TOPS, "bottom": ["Skirt"] if layout == "Top + skirt" else PANTS}
    keep = {"Keep the top": "top", "Keep the trousers / skirt": "bottom"}.get(first(f, "keep"))
    scope = feedback_slot(f, old)
    penalties, directions, banned = personal_history(request.get("preferences", []))
    banned.update(request.get("priorPairs", []))
    if old:
        banned.add("-".join(str(i["id"]) for i in old.values() if i["slot"] not in SLOTS.values()))
    popularity = request.get("popularity", {})
    pools = []
    for slot, categories in slots.items():
        if slot in old and slot == keep and (config.COLLECTION != "all_outfits" or approved(old[slot]["image"])):
            pools.append([(0., old[slot])])
            continue
        prefs = dict(a)
        if not scope or scope == slot:
            prefs.update(f)
        if first(prefs, "crop") == "Avoid crop / cropped details":
            prefs["avoids"] = [*prefs.get("avoids", []), "Cropped tops"]
        if first(prefs, "palette") != "Choose a specific catalog color":
            prefs.pop("catalogColor", None)
        if slot == "top" and first(prefs, "topType") in TOPS:
            categories = [first(prefs, "topType")]
        if slot == "bottom":
            kind = first(prefs, "bottomType") or first(prefs, "trouserType")
            if kind.startswith("Other"):
                kind = first(prefs, "trousers") or first(prefs, "trouserCategory")
            if kind in PANTS + ["Skirt"] and (first(f, "bottomType") or layout == "Top + trousers"):
                categories = [kind]
        terms = [first(prefs, k) for k in ("occasion","style","fit","palette","catalogColor","pattern","material","occasionAdjustment","sleeves","crop")]
        if slot == "dress" or categories == ["Skirt"]:
            terms.append(first(prefs, "length") or first(prefs, "dressLength"))
        prompt = "a fashion photo of " + (categories[0] if len(categories) == 1 else slot) + ", " + ", ".join(t for t in terms if t and t != "No preference")
        # Mỗi vị trí có một mô tả riêng. CLIP mã hóa mô tả để so với vector ảnh của món đồ.
        vector = clip.encode_texts([prompt])[0].cpu().tolist()
        excluded = {old[slot]["id"]} if scope == slot and slot in old else set()
        pools.append(candidates(q, clip, vector, slot, categories, prefs, excluded, popularity, penalties, directions))
    def score(pair):
        # Ghép các ứng viên độc lập. outfit_id của bộ ảnh gốc không tham gia chấm điểm.
        items = [i for _, i in pair]
        total = sum(s for s, _ in pair) + popularity.get("pair:" + "-".join(i["id"] for i in items), 0)
        if len(items) == 2:
            x, y = items
            neutral = sum(i["color"] in NEUTRAL for i in items)
            total += .45 * bool(neutral or x["color"] == y["color"])
            total += 2 * (neutral == 1 and first({**a, **f}, "palette") == "Accent color")
            loose = [bool(set(i["attributes"]) & CUES["Loose and comfortable"]) for i in items]
            if all(loose) and first({**a, **f}, "fit") == "Loose and comfortable":
                total += .8
            elif loose[1] and set(x["attributes"]) & CUES["Fitted"]:
                total += .35
        return total
    eligible = (pair for pair in product(*pools)
                if "-".join(item["id"] for _, item in pair) not in banned)
    best = max(eligible, key=score, default=None)
    if best is None:
        raise HTTPException(422, "No eligible combination remains for these preferences.")
    garments = [item for _, item in best]
    if config.COLLECTION != "all_outfits":
        return garments

    # Rank accessories only after choosing the garments, without expanding the pair search.
    prefs = {**a, **f}
    context = [first(prefs, k) for k in ("occasion", "occasionAdjustment", "style", "palette", "catalogColor")]
    context.extend(item["color"] + " " + item["category"] for item in garments)
    prompt = "Shoes, handbag and accessories for " + ", ".join(
        term for term in context if term and term != "No preference")
    vector = clip.encode_texts([prompt])[0].cpu().tolist()
    filt = models.Filter(must=[models.FieldCondition(key="category", match=models.MatchAny(any=list(SLOTS)))])
    hits = q.query_points(config.COLLECTION, query=vector, query_filter=filt,
                          limit=300, with_vectors=False).points
    return garments + select_accessories(hits, garments, IMAGE_ROOT, NEUTRAL, popularity)
