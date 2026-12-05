export interface CatalogItem { id: string; slot: string; category: string; color: string; image: string }
export interface Outfit {
  id: string;
  title: string;
  image: string;
  items?: CatalogItem[];
  description: string;
  author: string;
  likes: number;
  tags: string[];
  createdAt: string;
}

// Supplied reference outfits. No recommendation or community API is assumed.
export const OUTFITS: Outfit[] = [
  {
    id: "look-5",
    title: "Casual Autumn",
    image: "/images/outfit-5.jpg",
    description:
      "Soft layers, dark denim, and a matcha on the way. Made for taking the morning slowly.",
    author: "Linh Nguyen",
    likes: 128,
    tags: ["casual", "everyday", "autumn", "relaxed", "neutral"],
    createdAt: "2026-11-19T08:00:00Z",
  },
  {
    id: "look-7",
    title: "Weekend Vibe",
    image: "/images/outfit-7.jpg",
    description:
      "A little lilac for a coffee date. A playful tee and a flowing skirt keep things effortless.",
    author: "Emma Tran",
    likes: 86,
    tags: ["casual", "date", "summer", "colorful", "regular"],
    createdAt: "2026-11-18T08:00:00Z",
  },
  {
    id: "look-2",
    title: "Office Chic",
    image: "/images/outfit-2.jpg",
    description:
      "A soft grey knit, dark denim, and your everyday essentials. Simple, considered, ready to go.",
    author: "Sophie Le",
    likes: 214,
    tags: ["minimalist", "work", "classic", "neutral", "regular", "spring"],
    createdAt: "2026-11-17T08:00:00Z",
  },
  {
    id: "look-1",
    title: "A Little Catitude",
    image: "/images/outfit-1.jpg",
    description:
      "A statement knit meets wide-leg denim, with deep cherry accessories to tie it all together.",
    author: "Mai Anh",
    likes: 157,
    tags: ["casual", "date", "winter", "warm", "relaxed"],
    createdAt: "2026-11-16T08:00:00Z",
  },
  {
    id: "look-4",
    title: "Earth & Ease",
    image: "/images/outfit-4.jpg",
    description:
      "Olive knits and rich brown textures. An easy outfit for crisp air and unhurried afternoons.",
    author: "Alex Pham",
    likes: 192,
    tags: ["classic", "outdoor", "autumn", "neutral", "relaxed", "cool"],
    createdAt: "2026-11-15T08:00:00Z",
  },
  {
    id: "look-6",
    title: "After Hours",
    image: "/images/outfit-6.jpg",
    description:
      "Charcoal layers, tailored trousers, and a touch of silver. A quieter kind of statement.",
    author: "Minh Tran",
    likes: 246,
    tags: ["minimalist", "edgy", "work", "party", "winter", "mono", "slim"],
    createdAt: "2026-11-14T08:00:00Z",
  },
  {
    id: "look-3",
    title: "Cherry on Top",
    image: "/images/outfit-3.jpg",
    description:
      "Gingham and burgundy ballet flats bring a vintage feeling to your favourite dark jeans.",
    author: "Hana Vu",
    likes: 109,
    tags: ["bohemian", "classic", "date", "spring", "warm", "slim"],
    createdAt: "2026-11-13T08:00:00Z",
  },
];

export type Answers = Record<string, string[]>;
export type DiscoveryFilter = "For you" | "Latest" | "Most loved" | "Loved";

export function recommendOutfit(
  answers: Answers,
  excluded: string[] = [],
): Outfit {
  const aliases: Record<string, string[]> = {
    "School": ["everyday", "casual"], "Work": ["work"], "Street / casual outing": ["casual", "everyday"], "Date": ["date"], "Party": ["party"],
    "Simple and easy to wear": ["minimalist", "casual"], "Elegant": ["classic"], "Active": ["outdoor"], "Edgy": ["edgy"], "Soft / gentle": ["bohemian"],
    "Fitted": ["slim"], "Regular": ["regular"], "Loose and comfortable": ["relaxed"],
    "Light neutrals": ["neutral"], "Dark neutrals": ["mono"], "Warm tones": ["warm"], "Cool tones": ["cool"], "Accent color": ["colorful"],
  };
  // These aliases rank sample references; they do not assert catalog evidence.
  const preferences = Object.values(answers).flat().flatMap(value => aliases[value] ?? [value]);
  const eligible = OUTFITS.filter(outfit => answers.layout?.[0] === "Top + skirt" ? outfit.id === "look-7" : answers.layout?.[0] === "Top + trousers" ? outfit.id !== "look-7" : true);
  const candidates = eligible.filter((outfit) => !excluded.includes(outfit.id));
  const pool = candidates.length
    ? candidates
    : eligible.filter((outfit) => outfit.id !== excluded.at(-1));
  return (
    [...pool].sort((a, b) => {
      const score = (outfit: Outfit) =>
        outfit.tags.reduce(
          (sum, tag) => sum + (preferences.includes(tag) ? 1 : 0),
          0,
        );
      return score(b) - score(a);
    })[0] ?? eligible[0] ?? OUTFITS[0]
  );
}

export function filterOutfits(
  outfits: Outfit[],
  filter: DiscoveryFilter,
  query: string,
  liked: string[],
): Outfit[] {
  const search = query.trim().toLowerCase();
  return outfits
    .filter(
      (outfit) =>
        (filter !== "Loved" || liked.includes(outfit.id)) &&
        `${outfit.title} ${outfit.description} ${outfit.author} ${outfit.tags.join(" ")}`
          .toLowerCase()
          .includes(search),
    )
    .sort((a, b) =>
      filter === "Most loved"
        ? b.likes - a.likes
        : filter === "Latest"
          ? Date.parse(b.createdAt) - Date.parse(a.createdAt)
          : 0,
    );
}
