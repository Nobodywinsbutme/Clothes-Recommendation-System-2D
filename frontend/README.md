# STYLE w us — frontend

Next.js 14 App Router, React 18, TypeScript. Implements the supplied PDF's cream/merlot editorial design and uses all supplied images plus the styling video.

## Run

```sh
npm ci
npm run dev
```

Open http://localhost:3000. Select **Log in → Try the demo** to explore the complete flow without backend services. A fresh demo starts with an empty wardrobe.

```sh
npm run typecheck
npm test
npm run build
```

## Screens and behaviour

- `/`: public landing page, looping video with pause/audio controls and reduced-motion support.
- `/login`, `/register`: labelled, autofill-friendly forms, password visibility, pending/error states, and retained input after failures.
- `/dashboard`: personal studio, wardrobe artwork, and navigation.
- `/create`: age selection, seven style questions, preference-based sample selection, a three-question refinement loop, confirmation, naming, and saving. Answers survive Back navigation and same-tab reloads.
- `/wardrobe`: empty and populated states, locally saved outfits, and a keyboard-accessible Share button.
- `/discovery` (also `/discovery-public`): seven supplied outfit references, text/tag search, For you / Latest / Most loved / Loved filters, and likes. Guest likes lead to login.

## Integration boundaries and assumptions

- Work is confined to `frontend/`. Existing backend and AI services are unchanged.
- Branding, palette, typography, and navigation follow the PDF. Existing style questions are supplemented with the reference's wardrobe satisfaction question and a priority question because the PDF does not specify all seven question screens.
- Real login and registration use the existing `/api/auth/login`, `/api/auth/register`, and `/api/auth/me` contracts via `NEXT_PUBLIC_API_URL` (defaults to `http://localhost:8080`). Run the existing backend/database for these actions; the app never pretends a failed login succeeded.
- **Try the demo** is a separate, explicit browser session, not authentication. No demo password or account is created.
- Recommendation, discovery, social persistence, and garment imagery contracts are not implemented by the backend. This frontend therefore uses a typed local reference collection instead of calling placeholder endpoints. Preference matching is deterministic tag scoring, not AI inference. Age, satisfaction, and priority are retained as profile answers; available sample tags score style, occasion, palette, fit, and season.
- Wardrobes and likes are localStorage data, partitioned by signed-in email or demo identity. Draft answers use sessionStorage. These are frontend prototypes, not private server records; clearing browser data removes them and they do not sync across devices.
- Share adds a copy to the current user's **local** Discovery board. It does not publish to a server or other users. Visible copy identifies sample/local behaviour. Reference authors, counts, and dates are display fixtures.
- The existing history API is not used for sample saves: the supplied collages do not have real dataset garment IDs. Existing placeholder methods in `lib/api.ts` remain available for future integration but are not called by the new UI.
- Google Fonts provides Playfair Display and DM Sans, with local serif/sans fallbacks. All clothing images and video are served locally.

## Verification

`npm test` checks preference matching, rejection rollover, searching, liked-only filtering, sort order, and source immutability. `npm run typecheck` validates all routes/components. `npm run build` checks the production bundle.

Manual flow: demo login → create outfit → select age and answers → Not quite → refine → Love this look → confirm → name → save → share → Discovery → Loved. Also test guest likes, empty search, reload/back preservation, mobile navigation, and failed real login.

## Dependency audit

The requested Next.js 14 line is pinned to 14.2.35. The dependency audit on 2026-11-19 still reports two vulnerable packages: Next.js (critical) and its nested PostCSS (high). Fixing all reported advisories requires upgrading the framework major version; no automatic breaking upgrade was applied. Review these findings before public production deployment. The build passes, but that does not imply a clean security audit.
