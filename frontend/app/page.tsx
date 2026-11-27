import Link from "next/link";
import Image from "next/image";
import { SlidersHorizontal, Heart, Shirt } from "lucide-react";
import SiteShell from "@/components/site-shell";
import HeroVideo from "@/components/hero-video";
import { OUTFITS } from "@/lib/outfits";
export default function Home() {
  return (
    <SiteShell>
      <main id="main-content">
        <section className="hero container">
          <div className="hero-copy">
            <h1>
              A full closet.
              <br />
              Nothing to wear?
              <br />
              <em>We’ve got you.</em>
            </h1>
            <p className="hero-description">
              Turn “what should I wear?” into a look you love. A few questions,
              a little inspiration, and an outfit that feels like you.
            </p>
            <div className="hero-actions">
              <Link href="/register" className="button">
                Let’s start
              </Link>
              <Link href="/discovery" className="text-link">
                Find some inspiration
              </Link>
            </div>
            <p className="hero-note">Your style. At your own pace.</p>
          </div>
          <HeroVideo />
        </section>
        <section className="how-section">
          <div className="container how-grid">
            <div>
              <SlidersHorizontal size={22} />
              <div>
                <h2>Tell us what feels like you</h2>
                <p>A few simple questions about your style.</p>
              </div>
            </div>
            <div>
              <Shirt size={22} />
              <div>
                <h2>Meet your next outfit</h2>
                <p>Explore a look and make it your own.</p>
              </div>
            </div>
            <div>
              <Heart size={22} />
              <div>
                <h2>Keep the ones you love</h2>
                <p>A little wardrobe of your favourite looks.</p>
              </div>
            </div>
          </div>
        </section>
        <section className="container inspiration-section">
          <div className="section-heading">
            <div>
              <p className="eyebrow">THE INSPIRATION BOARD</p>
              <h2>A few looks to fall for.</h2>
            </div>
            <Link href="/discovery" className="text-link">
              Explore Discovery
            </Link>
          </div>
          <div className="inspiration-grid">
            {OUTFITS.slice(0, 3).map((outfit) => (
              <Link
                href="/discovery"
                className="inspiration-item"
                key={outfit.id}
              >
                <div className="inspiration-image">
                  <Image
                    src={outfit.image}
                    alt={outfit.description}
                    fill
                    sizes="(max-width: 600px) 90vw, 33vw"
                  />
                </div>
                <div className="inspiration-caption">
                  <h3>{outfit.title}</h3>
                  <span>{outfit.tags[0]}</span>
                </div>
              </Link>
            ))}
          </div>
        </section>
      </main>
    </SiteShell>
  );
}
