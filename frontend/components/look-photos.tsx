"use client";

import { useState } from "react";
import { catalogPhotoPath } from "@/lib/catalog-photo";
import { imageUrl } from "@/lib/studio-context";
import type { CatalogItem, Outfit } from "@/lib/outfits";

function ItemPhoto({ item }: { item: CatalogItem }) {
  const [source, setSource] = useState<"api" | "local" | "missing">("api");
  const label = [item.color, item.category].filter(Boolean).join(" ");
  const path = catalogPhotoPath(item.image);
  if (source === "missing") {
    return <span className="missing-photo" data-slot={item.slot} role="img"
      aria-label={`${label} photo unavailable`}>{label}</span>;
  }
  return (
    <img data-slot={item.slot} alt={label}
      src={source === "api" ? imageUrl(item) : `/catalog-photo/${path}`}
      onError={() => setSource(source === "api" && !path.includes("/") ? "local" : "missing")}
    />
  );
}

export default function LookPhotos({ outfit }: { outfit: Outfit }) {
  const items = outfit.items ?? [];
  const hasExtras = items.some(item => ["shoes", "bag", "accessory"].includes(item.slot));
  const pair = items.some(item => item.slot === "top") && items.some(item => item.slot === "bottom");
  const layout = hasExtras ? "look-complete" : pair ? "look-pair" : "";

  return (
    <div className={`look-photos ${layout}`}>
      {items.length ? (
        items.map(item => (
          <ItemPhoto key={item.id + ":" + item.image} item={item} />
        ))
      ) : (
        <img src={outfit.image} alt={outfit.description} />
      )}
    </div>
  );
}
