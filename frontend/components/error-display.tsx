"use client";

import { AlertCircle, RefreshCw } from "lucide-react";
import Button from "./button";

interface ErrorDisplayProps {
  message: string;
  onRetry?: () => void;
}

export default function ErrorDisplay({ message, onRetry }: ErrorDisplayProps) {
  return (
    <div
      className="flex flex-col items-center justify-center gap-4 rounded-xl p-8 text-center"
      style={{ background: "var(--color-beige-light)" }}
      role="alert"
    >
      <AlertCircle size={36} style={{ color: "var(--color-error)" }} />
      <p className="text-sm font-medium" style={{ color: "var(--color-error)" }}>
        {message}
      </p>
      {onRetry && (
        <Button variant="secondary" size="sm" icon={<RefreshCw size={14} />} onClick={onRetry}>
          Try again
        </Button>
      )}
    </div>
  );
}
