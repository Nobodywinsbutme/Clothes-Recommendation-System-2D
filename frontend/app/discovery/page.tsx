"use client";
import { useMemo, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";
import { Search, SlidersHorizontal, Heart, LoaderCircle } from "lucide-react";
import SiteShell from "@/components/site-shell";
import OutfitCard from "@/components/outfit-card";
import {
  OUTFITS,
  filterOutfits,
  type DiscoveryFilter,
  type Outfit,
} from "@/lib/outfits";
import { useAuth } from "@/lib/auth-context";
import { useStudio } from "@/lib/studio-context";
const FILTERS: DiscoveryFilter[] = ["For you", "Latest", "Most loved", "Loved"];
export default function DiscoveryPage() {
  const { user, loading } = useAuth();
  const { saved, liked, toggleLike, ready, error: storageError } = useStudio();
  const router = useRouter();
  const [filter, setFilter] = useState<DiscoveryFilter>("For you");
  const [query, setQuery] = useState("");
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const outfits = useMemo(() => {
    const shared: Outfit[] = saved
      .filter((item) => item.shared)
      .flatMap((item) => {
        const source = OUTFITS.find((outfit) => outfit.id === item.outfitId);
        return source
          ? [
              {
                ...source,
                id: `saved-${item.id}`,
                title: item.title,
                createdAt: item.createdAt,
                likes: 0,
                author: user?.displayName ?? "You",
              },
            ]
          : [];
      });
    return filterOutfits([...shared, ...OUTFITS], filter, query, liked);
  }, [saved, user, filter, query, liked]);
  function like(outfit: Outfit) {
    if (!user) {
      router.push("/login");
      return;
    }
    try {
      toggleLike(outfit.id);
      setError("");
      setMessage(
        `${outfit.title} ${liked.includes(outfit.id) ? "removed from" : "added to"} your loved outfits.`,
      );
    } catch (e) {
      setError((e as Error).message);
    }
  }
  return (
    <SiteShell>
      <main id="main-content" className="container discovery">
        <div className="page-heading">
          <Image
            className="discovery-socks"
            src="/images/socks.png"
            alt="A colourful row of socks hanging on a line"
            width={960}
            height={179}
            priority
          />
          <h1>Discover your next look.</h1>
          <p>Find a new favourite. Make it your own.</p>
        </div>
        <div className="discovery-toolbar">
          <div className="filter-list" role="group" aria-label="Filter outfits">
            {FILTERS.map((item) => (
              <button
                key={item}
                className={filter === item ? "active" : ""}
                aria-pressed={filter === item}
                onClick={() => setFilter(item)}
              >
                {item}
              </button>
            ))}
          </div>
          <div className="search-field">
            <label htmlFor="outfit-search" className="sr-only">
              Search outfits or styles
            </label>
            <Search size={19} aria-hidden="true" />
            <input
              id="outfit-search"
              type="search"
              placeholder="Search outfits or styles"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
        </div>
        <div className="results-caption">
          <span role="status">
            {outfits.length} {outfits.length === 1 ? "look" : "looks"} to
            explore
          </span>
          <span>
            <SlidersHorizontal size={14} /> Curated inspiration
          </span>
        </div>
        {(error || storageError) && (
          <p role="alert" className="error-message">
            {error || storageError}
          </p>
        )}
        <p className="sr-only" role="status">
          {message}
        </p>
        {loading || !ready ? (
          <div className="loading-view" role="status">
            <LoaderCircle className="spin" />
            <p>Opening the inspiration board…</p>
          </div>
        ) : outfits.length ? (
          <div className="outfit-grid">
            {outfits.map((outfit) => (
              <OutfitCard
                key={outfit.id}
                outfit={outfit}
                liked={liked.includes(outfit.id)}
                onLike={() => like(outfit)}
              />
            ))}
          </div>
        ) : (
          <div className="empty-state">
            <Heart size={32} />
            <h2>
              {filter === "Loved" && !query
                ? "A little room for favourites."
                : "No looks found just yet."}
            </h2>
            <p>
              {filter === "Loved" && !query
                ? "Tap the heart on an outfit you love and you’ll find it here."
                : "Try a different style, colour, or outfit name."}
            </p>
            <button
              className="button button-secondary"
              onClick={() => {
                setQuery("");
                setFilter("For you");
              }}
            >
              Explore all outfits
            </button>
          </div>
        )}
        <p className="local-note">
          Reference outfits for inspiration. Likes and shared looks are local to
          this browser.
        </p>
      </main>
    </SiteShell>
  );
}
