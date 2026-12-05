"""Retrieve DeepFashion candidates and rank compatible outfits."""
import os
import random
from itertools import product
from pathlib import Path

from fastapi import HTTPException
from qdrant_client import models

from . import config

IMAGE_ROOT = Path(os.getenv("CATALOG_IMAGE_DIR", Path(__file__).resolve().parents[2] / "data/img")).resolve()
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


def candidates(q, vector, slot, categories, answers, excluded, popularity):
    filt = models.Filter(must=[models.FieldCondition(key="category", match=models.MatchAny(any=categories))])
    hits = q.query_points(config.COLLECTION, query=vector, query_filter=filt, limit=100).points
    found = []
    for h in hits:
        p = h.payload
        if str(h.id) in excluded:
            continue
        image = Path(p["image"])
        if not image.parts or image.parts[0] != "img":
            continue
        path = (IMAGE_ROOT / Path(*image.parts[1:])).resolve()
        if not path.is_relative_to(IMAGE_ROOT) or not path.is_file():
            continue
        tags = {str(t).lower() for t in [p["category"], *p.get("attributes", [])]}
        if any(tags & AVOID.get(rule, set()) for rule in answers.get("avoids", [])):
            continue
        color = p.get("color", "")
        palette = first(answers, "palette")
        score = h.score + int(color in PALETTES.get(palette, set()) or color == first(answers, "catalogColor"))
        score += random.random() * .7 + .3 * popularity.get("item:" + str(h.id), 0)
        for key, weight in (("fit", 2), ("pattern", 2), ("material", 1), ("sleeves", 1), ("length", 1), ("dressLength", 1)):
            value = first(answers, key)
            if value and tags & CUES.get(value, {value.lower()}):
                score += weight
        found.append((score, {"id": str(h.id), "slot": slot, "category": p["category"], "color": color,
                              "image": image.as_posix(), "attributes": sorted(tags)}))
    if not found:
        raise HTTPException(422, f"No matching {slot} with an available photo. Try changing your preferences.")
    return found


def recommend(q, clip, request):
    a = request["answers"]
    f = request.get("feedback") or {}
    old = {i["slot"]: i for i in request.get("previous", [])}
    layout = first(a, "layout")
    dress = layout == "Dress" or "dress" in old
    slots = {"dress": ["Dress"]} if dress else {"top": TOPS, "bottom": ["Skirt"] if layout == "Top + skirt" else PANTS}
    keep = {"Keep the top": "top", "Keep the trousers / skirt": "bottom"}.get(first(f, "keep"))
    scope = {"Top": "top", "Bottom": "bottom", "Dress": "dress"}.get(first(f, "scope"))
    popularity = request.get("popularity", {})
    pools = []
    for slot, categories in slots.items():
        if slot in old and slot == keep:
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
        vector = clip.encode_texts([prompt])[0].cpu().tolist()
        pools.append(candidates(q, vector, slot, categories, prefs, {old[slot]["id"]} if slot in old else set(), popularity))
    def score(pair):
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
    return [item for _, item in max(product(*pools), key=score)]
