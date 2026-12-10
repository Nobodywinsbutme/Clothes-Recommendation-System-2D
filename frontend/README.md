# STYLE w us — frontend

Next.js App Router, React 18 and TypeScript. Cream/merlot styling with locally supplied images and video.

## Run

```sh
npm ci
npm run dev
```

Open http://localhost:3000. Sign in or register using the running backend; configure `NEXT_PUBLIC_API_URL` if it is not at http://localhost:8080. Login and registration no longer offer a demo entry point.

## Questionnaire and feedback

Question wording follows the live [Clothing Dislike questionnaire](https://docs.google.com/spreadsheets/d/1XLJgGGUKPziqgIFSi-k6hX9XPcXzW28zV_UF9hk2MJk/edit), read on 2026-12-03 (Question Bank, Dislike Scenarios, Flow & Rules).

- `/create` retains the introductory age screen and asks the seven required questions: occasion, layout, style, fit, palette, pattern and avoids. Specific color, trouser type and dress length appear conditionally. “None” is exclusive in the avoids question.
- “Not quite” opens one primary dislike reason, then only its matching questions: top style, bottom/dress style, color, pattern, material/surface, overall combination or occasion mismatch.
- Top questions branch into category, fit, sleeve or crop; bottom questions branch into category and optional skirt length. Color selection supports the 12 audited catalog color names. Material offers denim, cotton and knit texture.
- The current look stays visible. Back preserves the path; changing an answer clears dependent feedback answers. Scope and item-to-keep conflicts are rejected.
- Review shows the change before Apply. FastAPI retrieves new candidates from Qdrant and preserves the ID of a locked garment. Cancel returns to the current outfit.

## Running the complete demo

From the repository root, configure the MySQL variables, JWT secret, `QDRANT_URL`, `QDRANT_API_KEY` and `QDRANT_COLLECTION` in the ignored `.env`. Place DeepFashion photos under `data/img` using the paths from the indexed payloads. CLIP needs its ViT-B-32/openai weights on first use.

```sh
docker compose --profile full up -d --build
```

Open http://localhost:3000/register. Create a look, choose **Love this look**, give it a name and save. In Wardrobe choose **Share to Discovery**. A second account can now find the title on Discovery, Love it, reload the Loved tab and remove the heart. Private loved suggestions also appear in the owner's Loved tab before saving. The seven reference collages remain available in Discovery.

Spring Boot initializes `studio_looks` and `studio_loves` after creating the account tables. A look records its owner, item IDs and photo paths, answers, feedback and timestamps for saving and publishing. A unique account/look key makes a repeated Love idempotent. Previous browser wardrobes and hearts import when their owner signs in on the same browser. Legacy wardrobe entries start private and can be shared explicitly.

The API uses JWT for changes. `GET /api/studio` returns public looks and, when authenticated, the viewer's wardrobe and hearts. `POST /api/studio/suggest` accepts answers and optional previousId/feedback. `PUT /api/studio/{id}/love`, `/save` and `/share` apply the desired state. The backend serves catalog photos under `/api/catalog/img/`.

DeepFashion uses a questionnaire text embedding to retrieve image vectors, then scores candidates using garment attributes, palette, pair compatibility and community Love. The rules in the HTML guide were illustrated on a different catalog. Sparse metadata limits the detail that can be verified. No model training is needed for this flow.

## Other screens

- `/`: public landing page and video.
- `/login`, `/register`: account forms with pending/error states and password visibility.
- `/dashboard`: studio navigation.
- `/wardrobe`: saved looks and sharing.
- `/discovery`, `/discovery-public`: reference looks, search, filters and likes. Guest likes lead to login.

## Verification

```sh
npm run typecheck
npm test
npm run build
```

In restricted environments where Turbopack cannot bind an internal port, use `npm run build -- --webpack`.

Tests cover reference ranking/search/filtering, all seven feedback branches, conditional questionnaire controls, dress scope, supported sleeves and exclusive avoids. Manually check login/register without a demo panel, questionnaire Back navigation, each dislike path, upstream edits, cancel, review/apply and the no-match explanation.
