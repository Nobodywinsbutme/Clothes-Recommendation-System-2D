"use client";
import { useEffect, useRef, useState } from "react";
export default function HeroVideo() {
  const video = useRef<HTMLVideoElement>(null);
  const [error, setError] = useState(false);
  useEffect(() => {
    if (!window.matchMedia("(prefers-reduced-motion: reduce)").matches)
      void video.current?.play().catch(() => undefined);
  }, []);
  return (
    <div className="hero-media">
      <div className="media-caption">
        <span>THE EVERYDAY EDIT</span>
        <span>A little outfit inspiration</span>
      </div>
      <div className="video-stage">
        <video
          ref={video}
          loop
          muted
          playsInline
          preload="metadata"
          poster="/images/outfit-5.jpg"
          onError={() => setError(true)}
          aria-label="Clothing styling inspiration video"
        >
          <source src="/videos/styling.mp4" type="video/mp4" />
        </video>
        {error && (
          <p className="video-error" role="status">
            The video couldn’t load. You can still explore the outfits below.
          </p>
        )}
      </div>
    </div>
  );
}
