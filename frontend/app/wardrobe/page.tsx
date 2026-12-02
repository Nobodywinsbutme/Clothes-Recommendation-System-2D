"use client";
import Link from "next/link";
import Image from "next/image";
import { useState } from "react";
import { Check, Share2, Shirt, Plus, LoaderCircle } from "lucide-react";
import SiteShell from "@/components/site-shell";
import AuthGate from "@/components/auth-gate";
import { useStudio } from "@/lib/studio-context";
import { OUTFITS } from "@/lib/outfits";
export default function WardrobePage() {
  const { saved, ready, share, error: storageError } = useStudio();
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  return (
    <SiteShell>
      <AuthGate>
        <main id="main-content" className="container wardrobe-page">
          <div className="page-heading">
            <h1>Here is your wardrobe.</h1>
            <p>Your own little collection of looks you love.</p>
          </div>
          <div className="wardrobe-toolbar">
            <span>
              {saved.length} saved {saved.length === 1 ? "outfit" : "outfits"}
            </span>
            <Link href="/create" className="button">
              <Plus size={17} />
              Create an outfit
            </Link>
          </div>
          {(error || storageError) && (
            <p className="error-message" role="alert">
              {error || storageError}
            </p>
          )}
          <p role="status" className="success-message">
            {message}
          </p>
          {!ready ? (
            <div className="loading-view" role="status">
              <LoaderCircle className="spin" />
              Loading your wardrobe…
            </div>
          ) : saved.length ? (
            <div className="outfit-grid">
              {saved.map((item) => {
                const outfit = OUTFITS.find(
                  (look) => look.id === item.outfitId,
                )!;
                return (
                  <article className="saved-card" key={item.id}>
                    <div className="outfit-image">
                      <Image
                        src={outfit.image}
                        alt={outfit.description}
                        fill
                        sizes="(max-width: 650px) 90vw, 33vw"
                      />
                    </div>
                    <div className="saved-card-copy">
                      <h2>{item.title}</h2>
                      <p>
                        Saved{" "}
                        {new Intl.DateTimeFormat("en", {
                          month: "short",
                          day: "numeric",
                        }).format(new Date(item.createdAt))}
                      </p>
                      <button
                        className="button button-secondary full-width"
                        disabled={item.shared}
                        onClick={() => {
                          try {
                            share(item.id);
                            setError("");
                            setMessage(
                              `${item.title} is now in your local Discovery board.`,
                            );
                          } catch (e) {
                            setError((e as Error).message);
                          }
                        }}
                      >
                        {item.shared ? (
                          <Check size={17} />
                        ) : (
                          <Share2 size={17} />
                        )}
                        {item.shared
                          ? "Shared to Discovery"
                          : "Share to Discovery"}
                      </button>
                    </div>
                  </article>
                );
              })}
            </div>
          ) : (
            <div className="empty-state">
              <Shirt size={38} />
              <h2>Your next favourite belongs here.</h2>
              <p>
                Let’s find your first look. Answer a few style questions, then
                save the outfit you love.
              </p>
              <Link href="/create" className="button">
                Create your first outfit
              </Link>
            </div>
          )}
          <p className="local-note">
            Your wardrobe is saved in this browser. Sharing adds a look to your
            local Discovery board.
          </p>
        </main>
      </AuthGate>
    </SiteShell>
  );
}
