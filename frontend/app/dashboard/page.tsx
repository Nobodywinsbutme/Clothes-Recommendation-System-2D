"use client";
import Link from "next/link";
import Image from "next/image";
import { Shirt, PanelsTopLeft, Compass } from "lucide-react";
import SiteShell from "@/components/site-shell";
import AuthGate from "@/components/auth-gate";
import { useAuth } from "@/lib/auth-context";
export default function Dashboard() {
  const { user, isDemo } = useAuth();
  return (
    <SiteShell>
      <AuthGate>
        <main id="main-content" className="container dashboard">
          <div className="page-heading">
            <p className="eyebrow">YOUR PERSONAL STYLE SPACE</p>
            <h1>
              Welcome back
              {user && !isDemo ? `, ${user.displayName.split(" ")[0]}` : ""}.
            </h1>
            <p>
              A new look, an old favourite, or a little inspiration. Where shall
              we start?
            </p>
          </div>
          <div className="wardrobe-illustration">
            <Image
              src="/images/wardrobe.png"
              alt="Watercolour dresses, tops, and trousers hanging in a wardrobe"
              width={900}
              height={430}
              priority
            />
          </div>
          <div className="dashboard-links">
            <Link href="/create" className="dashboard-link featured">
              <Shirt />
              <h2>Create new outfit</h2>
              <p>
                Find a look made for you. Start with a few details about your
                style.
              </p>
              <span>Start styling</span>
            </Link>
            <Link href="/wardrobe" className="dashboard-link">
              <PanelsTopLeft />
              <h2>View your history</h2>
              <p>
                Revisit the outfits you’ve created and rediscover your
                favourites.
              </p>
              <span>Open your wardrobe</span>
            </Link>
            <Link href="/discovery" className="dashboard-link">
              <Compass />
              <h2>Discovery</h2>
              <p>Explore our inspiration board and find a fresh perspective.</p>
              <span>Explore the outfits</span>
            </Link>
          </div>
          <p className="local-note">
            {isDemo ? "Demo studio" : "Style studio"} · Sample recommendations
            and your wardrobe are saved in this browser.
          </p>
        </main>
      </AuthGate>
    </SiteShell>
  );
}
