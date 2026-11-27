"use client";

import { Loader2 } from "lucide-react";

export default function LoadingScreen({ message = "Loading…" }: { message?: string }) {
  return (
    <div
      className="flex min-h-[60vh] flex-col items-center justify-center gap-4"
      role="status"
      aria-live="polite"
    >
      <Loader2 size={32} className="animate-spin" style={{ color: "var(--color-merlot)" }} />
      <p className="text-sm" style={{ color: "var(--color-gray-warm)" }}>
        {message}
      </p>
    </div>
  );
}
