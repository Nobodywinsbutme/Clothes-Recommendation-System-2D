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
- Review shows the proposed changes before Apply. Cancel leaves the outfit and confirmed feedback unchanged. Apply is protected against duplicate clicks and stores the request in the current session draft. Long-term learning is not enabled.

## Integration limits

Recommendations currently rank seven static outfit collages. They have no catalog garment IDs or verified per-item category, color, fit, pattern, material or avoid evidence. Sample ranking uses approximate style/occasion/fit/palette aliases; it is not catalog filtering or AI inference.

The garment replacement API and `items.jsonl` are not present in this checkout. Consequently Apply records a confirmed change request and reports that no verified replacement is available, retaining the original outfit. It does not fabricate item preservation, recolor an image or treat the whole outfit as disliked. Catalog answer choices describe the audited questionnaire vocabulary; runtime candidate counts are unavailable. Unknown tags do not satisfy an avoid: generation stops with an explanation when explicit avoids require verification. A requested dress also reports no match because the supplied collages contain separate pieces.

The question builder supports a future dress context, including dress length and hiding absent tops; current collage feedback uses the separates context. Add real item/slot metadata and candidate availability before enabling garment replacement. Backend authentication contracts remain unchanged.

Wardrobes and likes use localStorage partitioned by user email. Style drafts and confirmed feedback use sessionStorage (`style-draft:v2`); earlier drafts are not reused with the changed questionnaire. Data does not sync across devices. Share adds a copy to the user's local discovery board.

## Other screens

- `/`: public landing page and video.
- `/login`, `/register`: account forms with pending/error states and password visibility.
- `/dashboard`: studio navigation.
- `/wardrobe`: locally saved looks and sharing.
- `/discovery`, `/discovery-public`: reference looks, search, filters and likes. Guest likes lead to login.

## Verification

```sh
npm run typecheck
npm test
npm run build
```

In restricted environments where Turbopack cannot bind an internal port, use `npm run build -- --webpack`.

Tests cover reference ranking/search/filtering, all seven feedback branches, conditional questionnaire controls, dress scope, supported sleeves and exclusive avoids. Manually check login/register without a demo panel, questionnaire Back navigation, each dislike path, upstream edits, cancel, review/apply and the no-match explanation. Real replacement generation remains an integration task.
