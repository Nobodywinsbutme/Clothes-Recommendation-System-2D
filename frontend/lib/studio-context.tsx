"use client";

import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "./auth-context";
import { OUTFITS } from "./outfits";

export interface SavedOutfit {
  id: string;
  outfitId: string;
  title: string;
  createdAt: string;
  shared: boolean;
}
interface StudioData {
  saved: SavedOutfit[];
  liked: string[];
}
const EMPTY: StudioData = { saved: [], liked: [] };
interface Studio extends StudioData {
  ready: boolean;
  error: string;
  clearError: () => void;
  save: (outfitId: string, title: string) => void;
  share: (id: string) => void;
  toggleLike: (id: string) => void;
}
const Context = createContext<Studio | null>(null);
export function useStudio() {
  const value = useContext(Context);
  if (!value) throw new Error("StudioProvider is required");
  return value;
}

export function StudioProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const key = user ? `style-studio:v1:${user.email}` : null;
  const [loadedKey, setLoadedKey] = useState<string | null | undefined>(
    undefined,
  );
  const [data, setData] = useState<StudioData>(EMPTY);
  const [error, setError] = useState("");
  useEffect(() => {
    setError("");
    try {
      const raw = key ? localStorage.getItem(key) : null;
      const parsed: unknown = raw ? JSON.parse(raw) : EMPTY;
      if (!isStudioData(parsed)) throw new Error("Invalid wardrobe data");
      setData(parsed);
    } catch {
      setData(EMPTY);
      setError(
        "Your saved wardrobe could not be read. Existing browser data has not been changed.",
      );
    }
    setLoadedKey(key);
  }, [key]);

  function persist(next: StudioData) {
    if (!key || loadedKey !== key)
      throw new Error("Please sign in and wait for your wardrobe to load.");
    if (error) throw new Error(error);
    try {
      localStorage.setItem(key, JSON.stringify(next));
    } catch {
      throw new Error(
        "Your browser could not save this change. Please enable browser storage or free up space and try again.",
      );
    }
    setData(next);
  }
  const visible = loadedKey === key ? data : EMPTY;
  return (
    <Context.Provider
      value={{
        ...visible,
        ready: loadedKey === key,
        error,
        clearError: () => setError(""),
        save: (outfitId, title) => {
          if (!title.trim()) throw new Error("Give your outfit a name first.");
          persist({
            ...data,
            saved: [
              {
                id: crypto.randomUUID(),
                outfitId,
                title: title.trim(),
                createdAt: new Date().toISOString(),
                shared: false,
              },
              ...data.saved,
            ],
          });
        },
        share: (id) =>
          persist({
            ...data,
            saved: data.saved.map((item) =>
              item.id === id ? { ...item, shared: true } : item,
            ),
          }),
        toggleLike: (id) =>
          persist({
            ...data,
            liked: data.liked.includes(id)
              ? data.liked.filter((item) => item !== id)
              : [...data.liked, id],
          }),
      }}
    >
      {children}
    </Context.Provider>
  );
}

function isStudioData(value: unknown): value is StudioData {
  if (!value || typeof value !== "object") return false;
  const data = value as StudioData;
  return (
    Array.isArray(data.liked) &&
    data.liked.every((id) => typeof id === "string") &&
    Array.isArray(data.saved) &&
    data.saved.every(
      (item) =>
        item &&
        typeof item.id === "string" &&
        typeof item.title === "string" &&
        typeof item.shared === "boolean" &&
        typeof item.createdAt === "string" &&
        !Number.isNaN(Date.parse(item.createdAt)) &&
        OUTFITS.some((outfit) => outfit.id === item.outfitId),
    )
  );
}
