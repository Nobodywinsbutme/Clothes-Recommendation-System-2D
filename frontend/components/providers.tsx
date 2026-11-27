"use client";
import { AuthProvider } from "@/lib/auth-context";
import { StudioProvider } from "@/lib/studio-context";
import type { ReactNode } from "react";
export default function Providers({ children }: { children: ReactNode }) {
  return (
    <AuthProvider>
      <StudioProvider>{children}</StudioProvider>
    </AuthProvider>
  );
}
