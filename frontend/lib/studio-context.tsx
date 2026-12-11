"use client";
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { usePathname } from "next/navigation";
import { useAuth } from "./auth-context";
import { request, API } from "./api";
import { OUTFITS, type Answers, type CatalogItem, type Outfit } from "./outfits";

interface ServerLook {
  id: string; title: string; author: string; items: CatalogItem[]; createdAt: string;
  mine: boolean; saved: boolean; shared: boolean; likes: number;
}
interface Board { looks: ServerLook[]; liked: string[]; sampleCounts: Record<string, number> }
const EMPTY: Board = { looks: [], liked: [], sampleCounts: {} };
function view(look: ServerLook): Outfit {
  const items = look.items;
  const sampleId = (items[0] as CatalogItem & {sampleId?:string})?.sampleId;
  const sample = sampleId && OUTFITS.find(o=>o.id===sampleId);
  if (sample) return {...sample,id:look.id,title:look.title,author:look.author,likes:look.likes,createdAt:look.createdAt};
  return { ...look, items, image: imageUrl(items[0]), description: items.map(i => i.color+" "+i.category).join(" + "),
    tags: [...new Set(items.flatMap(i => [i.category,i.color]))] };
}
export function imageUrl(item: CatalogItem) {
  // Qdrant payloads use "all_outfits/items/x.png" and the backend serves
  // catalog/img/all_outfits/items/x.png. Older payloads prefix "img/".
  const path = item.image.startsWith("img/") ? item.image.slice("img/".length) : item.image;
  return API + "/api/catalog/img/" + path.split("/").map(encodeURIComponent).join("/");
}
function useBoard() {
  const { token, loading, user } = useAuth();
  const email = user?.email;
  const pathname = usePathname();
  const [state, setState] = useState<{token: string | null; board: Board}>();
  const [error, setError] = useState("");
  const version = useRef(0);
  const headers = token ? { Authorization: "Bearer " + token } : undefined;
  const refresh = useCallback(async () => {
    const seq = ++version.current;
    try {
      if (token && email) {
        const legacyKey = "style-studio:v1:"+email;
        const raw = localStorage.getItem(legacyKey);
        if (raw && localStorage.getItem(legacyKey+":imported") !== "yes") {
          await request("/api/studio/import", {method:"POST", headers:{Authorization:"Bearer "+token}, body:raw});
          localStorage.setItem(legacyKey+":imported","yes");
        }
      }
      const board = await request<Board>("/api/studio", {cache:"no-store", headers: token ? {Authorization:"Bearer "+token} : undefined});
      if (seq === version.current) {setState({token,board}); setError("");}
    } catch (e) { if (seq === version.current) setError((e as Error).message); }
  },[token,email]);
  useEffect(() => {
    if (loading) return;
    void refresh();
    const focus = () => { void refresh(); };
    window.addEventListener("focus",focus);
    return () => { version.current++; window.removeEventListener("focus",focus); };
  },[refresh,loading,pathname]);
  const board = state?.token === token ? state.board : EMPTY;
  async function mutate(id:string, action:string, body:object) {
    if (!token) throw Error("Please sign in.");
    await request("/api/studio/"+encodeURIComponent(id)+"/"+action,{method:"PUT",headers,body:JSON.stringify(body)});
    await refresh();
  }
  async function suggest(answers:Answers,previousId?:string,feedback?:Answers) {
    const result = await request<ServerLook>("/api/studio/suggest",{method:"POST",headers,signal:AbortSignal.timeout(180000),
      body:JSON.stringify({answers,previousId,feedback})});
    return view(result);
  }
  const samples = OUTFITS.map(o=>({...o,likes:(board.sampleCounts[o.id] ?? 0)}));
  return { ready: !loading && (state?.token===token || Boolean(error)), error, liked:board.liked,
    saved:board.looks.filter(l=>l.mine && l.saved).map(l=>({...view(l),shared:l.shared})),
    publicLooks:[...board.looks.filter(l=>l.shared).map(view),...samples],
    privateLoved:board.looks.filter(l=>l.mine && !l.shared && board.liked.includes(l.id)).map(view),
    suggest, save:(id:string,title:string)=>mutate(id,"save",{title}),
    share:(id:string)=>mutate(id,"share",{}), love:(id:string,liked:boolean)=>mutate(id,"love",{liked}) };
}
const Context=createContext<ReturnType<typeof useBoard> | null>(null);
export function StudioProvider({children}:{children:ReactNode}) {
  const board=useBoard();
  return <Context.Provider value={board}>{children}</Context.Provider>;
}
export function useStudio() {
  const studio=useContext(Context);
  if (!studio) throw Error("StudioProvider is required");
  return studio;
}
