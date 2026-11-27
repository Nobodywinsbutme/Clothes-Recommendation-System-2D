"use client";
import Image from "next/image";
import { Heart } from "lucide-react";
import type { Outfit } from "@/lib/outfits";
export default function OutfitCard({
  outfit,
  liked,
  onLike,
}: {
  outfit: Outfit;
  liked: boolean;
  onLike: () => void;
}) {
  return (
    <article className="outfit-card">
      <div className="card-author">
        <span className="avatar" aria-hidden="true">
          {outfit.author
            .split(" ")
            .map((word) => word[0])
            .slice(0, 2)
            .join("")}
        </span>
        <div>
          <p>{outfit.author}</p>
          <span>
            {outfit.id.startsWith("saved-")
              ? "From your wardrobe"
              : "Inspiration edit"}
          </span>
        </div>
      </div>
      <div className="outfit-image">
        <Image
          src={outfit.image}
          alt={outfit.description}
          fill
          sizes="(max-width: 650px) 90vw, (max-width: 1000px) 45vw, 30vw"
        />
      </div>
      <div className="outfit-copy">
        <h2>{outfit.title}</h2>
        <p>{outfit.description}</p>
        <div className="outfit-tags">
          {outfit.tags.slice(0, 2).map((tag) => (
            <span key={tag}>#{tag}</span>
          ))}
        </div>
      </div>
      <div className="outfit-card-footer">
        <button
          className={`like-button ${liked ? "is-liked" : ""}`}
          aria-pressed={liked}
          aria-label={`${liked ? "Unlike" : "Like"} ${outfit.title}`}
          onClick={onLike}
        >
          <Heart size={18} fill={liked ? "currentColor" : "none"} />
          <span>
            {liked ? "Liked" : "Like"} · {outfit.likes + Number(liked)}
          </span>
        </button>
        <span>
          {outfit.id.startsWith("saved-") ? "Shared locally" : "Sample outfit"}
        </span>
      </div>
    </article>
  );
}
