"use client";

import { FolderOpen } from "lucide-react";
import type { ReactNode } from "react";

interface EmptyStateProps {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
}

export default function EmptyState({ icon, title, description, action }: EmptyStateProps) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 py-16 text-center">
      <span style={{ color: "var(--color-gray-warm)" }}>
        {icon ?? <FolderOpen size={40} />}
      </span>
      <h3 className="font-serif text-lg font-semibold" style={{ color: "var(--color-merlot)" }}>
        {title}
      </h3>
      {description && (
        <p className="max-w-xs text-sm" style={{ color: "var(--color-gray-warm)" }}>
          {description}
        </p>
      )}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}
