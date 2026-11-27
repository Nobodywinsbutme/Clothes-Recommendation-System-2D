import Link from "next/link";
import SiteShell from "@/components/site-shell";
export default function NotFound() {
  return (
    <SiteShell>
      <main id="main-content" className="empty-state">
        <h1>This look is a little lost.</h1>
        <p>We couldn’t find that page.</p>
        <Link href="/" className="button">
          Back to home
        </Link>
      </main>
    </SiteShell>
  );
}
