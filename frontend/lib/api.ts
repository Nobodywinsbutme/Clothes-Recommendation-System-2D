export const API = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

/* ---------- helpers ---------- */

function authHeader(token: string): HeadersInit {
  return { Authorization: `Bearer ${token}` };
}

export async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`${API}${path}`, {
    ...init,
    // 60 giây: đủ cho cold start của BE trên Render; suggest tự đặt timeout riêng dài hơn.
    signal: init?.signal ?? AbortSignal.timeout(60000),
    headers: { "Content-Type": "application/json", ...(init?.headers ?? {}) },
  });
  if (!res.ok) {
    const body = await res.json().catch(() => ({}));
    throw new Error(body.message ?? body.error ?? `Request failed (${res.status})`);
  }
  return res.json() as Promise<T>;
}

/* ---------- types ---------- */

export type AuthResponse = { token: string; email: string; displayName: string };
export type MeResponse = { id: number; email: string; displayName: string };
export type HistoryItem = {
  id: number;
  title: string;
  itemIds: string[];
  createdAt: string;
};
export type OutfitItem = {
  id: string;
  imageUrl: string;
  category: string;
  name: string;
};
export type DiscoveryOutfit = {
  id: string;
  title: string;
  items: OutfitItem[];
  author: string;
  likes: number;
  likedByMe: boolean;
  createdAt: string;
};

/* ---------- api ---------- */

export const api = {
  /* health */
  health: () => request<{ service: string; status: string }>("/api/health"),
  pingAi: () => request<Record<string, unknown>>("/api/ping-ai"),

  /* auth */
  register: (email: string, password: string, displayName: string) =>
    request<AuthResponse>("/api/auth/register", {
      method: "POST",
      body: JSON.stringify({ email, password, displayName }),
    }),
  login: (email: string, password: string) =>
    request<AuthResponse>("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password }),
    }),
  me: (token: string) =>
    request<MeResponse>("/api/auth/me", { headers: authHeader(token) }),

  /* history / wardrobe */
  getHistory: (token: string) =>
    request<HistoryItem[]>("/api/history", { headers: authHeader(token) }),
  saveOutfit: (token: string, title: string, itemIds: string[]) =>
    request<HistoryItem>("/api/history", {
      method: "POST",
      headers: authHeader(token),
      body: JSON.stringify({ title, itemIds }),
    }),

  /* AI recommend (placeholder – hits AI service through backend) */
  recommend: (token: string, profile: Record<string, unknown>) =>
    request<{ outfit: OutfitItem[] }>("/api/recommend", {
      method: "POST",
      headers: authHeader(token),
      body: JSON.stringify(profile),
    }),

  /* discovery (placeholder) */
  discovery: (token?: string, filter?: string, search?: string) => {
    const params = new URLSearchParams();
    if (filter) params.set("filter", filter);
    if (search) params.set("q", search);
    const headers: HeadersInit = { "Content-Type": "application/json" };
    if (token) Object.assign(headers, authHeader(token));
    return request<DiscoveryOutfit[]>(`/api/discovery?${params}`, { headers });
  },
  likeOutfit: (token: string, outfitId: string) =>
    request<{ liked: boolean }>(`/api/discovery/${outfitId}/like`, {
      method: "POST",
      headers: authHeader(token),
    }),
  shareOutfit: (token: string, historyId: number) =>
    request<{ id: string }>(`/api/history/${historyId}/share`, {
      method: "POST",
      headers: authHeader(token),
    }),
};
