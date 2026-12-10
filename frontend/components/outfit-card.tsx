"use client";
import LookPhotos from "./look-photos";
import { Heart } from "lucide-react";
import { useEffect, useRef } from "react";
import { useAuth } from "@/lib/auth-context";
import { API } from "@/lib/api";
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
  const article = useRef<HTMLElement>(null);
  const { token } = useAuth();
  useEffect(() => {
    if (!token || !article.current || !outfit.items?.length) return;
    const observer = new IntersectionObserver(entries => {
      if (!entries.some(entry => entry.isIntersecting)) return;
      observer.disconnect();
      void fetch(API + "/api/studio/" + encodeURIComponent(outfit.id) + "/impression", {
        method: "PUT", headers: {Authorization: "Bearer " + token},
      }).catch(() => {});
    });
    observer.observe(article.current);
    return () => observer.disconnect();
  }, [token, outfit.id, outfit.items?.length]);
  return (
    <article className="outfit-card" ref={article}>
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
            {outfit.items?.length
              ? "Community outfit"
              : "Inspiration edit"}
          </span>
        </div>
      </div>
      <div className="outfit-image">
        <LookPhotos outfit={outfit}/>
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
            {liked ? "Liked" : "Like"} · {outfit.likes}
          </span>
        </button>
        <span>
          {outfit.items?.length ? "Outfit" : "Sample outfit"}
        </span>
      </div>
    </article>
  );
}
