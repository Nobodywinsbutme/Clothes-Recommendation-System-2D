"use client";

import { forwardRef, type InputHTMLAttributes, type ReactNode } from "react";

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  error?: string;
  hint?: string;
  icon?: ReactNode;
}

const Input = forwardRef<HTMLInputElement, InputProps>(
  ({ label, error, hint, icon, id, className = "", ...rest }, ref) => {
    const inputId = id ?? label.toLowerCase().replace(/\s+/g, "-");
    const errorId = `${inputId}-error`;
    const hintId = `${inputId}-hint`;

    return (
      <div className={`flex flex-col gap-1.5 ${className}`}>
        <label
          htmlFor={inputId}
          className="text-sm font-medium"
          style={{ color: "var(--color-charcoal)" }}
        >
          {label}
        </label>
        <div className="relative">
          {icon && (
            <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-gray-400">
              {icon}
            </span>
          )}
          <input
            ref={ref}
            id={inputId}
            aria-invalid={!!error}
            aria-describedby={error ? errorId : hint ? hintId : undefined}
            className={`w-full rounded-lg border px-3 py-2.5 text-sm transition-colors focus:ring-2 ${
              icon ? "pl-10" : ""
            } ${
              error
                ? "border-red-400 focus:ring-red-200"
                : "border-gray-300 focus:border-[var(--color-merlot)] focus:ring-[var(--color-pink-light)]"
            }`}
            style={{ background: "var(--color-beige-light)" }}
            {...rest}
          />
        </div>
        {error && (
          <p id={errorId} role="alert" className="text-xs" style={{ color: "var(--color-error)" }}>
            {error}
          </p>
        )}
        {hint && !error && (
          <p id={hintId} className="text-xs" style={{ color: "var(--color-gray-warm)" }}>
            {hint}
          </p>
        )}
      </div>
    );
  },
);

Input.displayName = "Input";
export default Input;
