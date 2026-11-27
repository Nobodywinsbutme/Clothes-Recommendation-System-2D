import SiteShell from "@/components/site-shell";
import AuthGate from "@/components/auth-gate";
import OutfitBuilder from "@/components/outfit-builder";
export default function CreatePage() {
  return (
    <SiteShell>
      <AuthGate>
        <OutfitBuilder />
      </AuthGate>
    </SiteShell>
  );
}
