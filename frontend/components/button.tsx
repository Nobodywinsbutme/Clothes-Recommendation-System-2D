"use client";

import { type ButtonHTMLAttributes, forwardRef, type ReactNode } from "react";
import { Loader2 } from "lucide-react";

type Variant = "primary" | "secondary" | "ghost" | "pill";
type Size = "sm" | "md" | "lg";

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  size?: Size;
  loading?: boolean;
  icon?: ReactNode;
}

const styles: Record<Variant, string> = {
  primary:
    "bg-[var(--color-merlot)] text-white hover:bg-[var(--color-merlot-dark)] active:scale-[0.98]",
  secondary:
    "bg-[var(--color-beige-light)] text-[var(--color-merlot)] border border-[var(--color-merlot)]/30 hover:bg-[var(--color-pink-light)]/40",
  ghost:
    "bg-transparent text-[var(--color-merlot)] hover:bg-[var(--color-pink-light)]/30",
  pill:
    "rounded-full bg-[var(--color-beige-light)] text-[var(--color-charcoal)] border border-[var(--color-gray-line)] hover:border-[var(--color-merlot)] hover:text-[var(--color-merlot)]",
};

const sizes: Record<Size, string> = {
  sm: "px-3 py-1.5 text-xs gap-1",
  md: "px-5 py-2.5 text-sm gap-2",
  lg: "px-7 py-3 text-base gap-2",
};

const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  ({ variant = "primary", size = "md", loading, icon, children, disabled, className = "", ...rest }, ref) => {
    return (
      <button
        ref={ref}
        disabled={disabled || loading}
        className={`inline-flex items-center justify-center rounded-lg font-medium transition-all disabled:pointer-events-none disabled:opacity-50 ${styles[variant]} ${sizes[size]} ${className}`}
        {...rest}
      >
        {loading ? <Loader2 size={16} className="animate-spin" /> : icon}
        {children}
      </button>
    );
  },
);

Button.displayName = "Button";
export default Button;
