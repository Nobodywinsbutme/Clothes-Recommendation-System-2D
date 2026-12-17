import { readFile } from "node:fs/promises";
import { join } from "node:path";

// Local development and Compose can serve the same catalog if the API image fails.
export async function GET(_request: Request, context: { params: Promise<{ filename: string }> }) {
  const { filename } = await context.params;
  if (!/^[a-zA-Z0-9_-]+\.(jpg|png)$/.test(filename)) {
    return new Response(null, { status: 404 });
  }
  const root = process.env.CATALOG_IMAGE_DIR || join(process.cwd(), "../data/all_outfits/items");
  try {
    const bytes = await readFile(join(root, filename));
    return new Response(new Uint8Array(bytes), {
      headers: {
        "Content-Type": filename.endsWith(".png") ? "image/png" : "image/jpeg",
        "Cache-Control": "public, max-age=3600",
      },
    });
  } catch {
    return new Response(null, { status: 404 });
  }
}
