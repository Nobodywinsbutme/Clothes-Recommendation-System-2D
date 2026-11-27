import Navbar from "./navbar";
import Link from "next/link";
import type { ReactNode } from "react";
export default function SiteShell({ children }: { children: ReactNode }) {
  return (
    <>
      <a href="#main-content" className="skip-link">
        Skip to content
      </a>
      <Navbar />
      {children}
      <footer className="site-footer">
        <Link href="/" className="footer-brand">
          STYLE w us
        </Link>
        <p>Your wardrobe. Your inspiration. Your way.</p>
        <span>Made for your everyday.</span>
      </footer>
    </>
  );
}
