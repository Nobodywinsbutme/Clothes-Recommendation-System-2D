"use client";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useAuth } from "@/lib/auth-context";
import { Menu, X, LogOut } from "lucide-react";
import { useState } from "react";
export default function Navbar() {
  const { user, logout, isDemo } = useAuth();
  const path = usePathname();
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const links = user
    ? [
        ["/dashboard", "Homepage"],
        ["/discovery", "Discovery"],
        ["/wardrobe", "History"],
      ]
    : [
        ["/discovery", "Discovery"],
        ["/login", "Log in"],
        ["/register", "Register"],
      ];
  return (
    <header className="site-header">
      <nav className="nav-inner" aria-label="Main navigation">
        <Link
          href={user ? "/dashboard" : "/"}
          className="wordmark"
          aria-label="Style with us home"
          onClick={() => setOpen(false)}
        >
          <strong>STYLE</strong>
          <span>w us</span>
        </Link>
        <button
          className="menu-toggle"
          onClick={() => setOpen(!open)}
          aria-expanded={open}
          aria-controls="nav-links"
          aria-label={open ? "Close navigation" : "Open navigation"}
        >
          {open ? <X /> : <Menu />}
        </button>
        <div id="nav-links" className={`nav-links ${open ? "is-open" : ""}`}>
          {links.map(([href, label]) => (
            <Link
              key={href}
              href={href}
              onClick={() => setOpen(false)}
              aria-current={path === href ? "page" : undefined}
              className={`${href === "/register" ? "nav-register" : ""} ${href === "/login" ? "nav-login" : ""}`}
            >
              {label}
            </Link>
          ))}
          {user && (
            <>
              <span className="nav-person">
                {isDemo ? "Demo" : user.displayName}
              </span>
              <button
                className="icon-button logout"
                onClick={() => {
                  logout();
                  setOpen(false);
                  router.push("/");
                }}
                aria-label="Log out"
              >
                <LogOut size={19} />
              </button>
            </>
          )}
        </div>
      </nav>
    </header>
  );
}
