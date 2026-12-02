"use client";
import { useAuth } from "@/lib/auth-context";
import { useEffect, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { LoaderCircle } from "lucide-react";
export default function AuthGate({ children }: { children: ReactNode }) {
  const { user, loading } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (!loading && !user) router.replace("/login");
  }, [loading, user, router]);
  if (loading || !user)
    return (
      <main id="main-content" className="loading-view" role="status">
        <LoaderCircle className="spin" />
        <p>{loading ? "Opening your studio…" : "Taking you to log in…"}</p>
      </main>
    );
  return children;
}
