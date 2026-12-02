# Next.js Web App Archetype

A ready-to-run Next.js 15 (App Router) application archetype built and maintained by the **Wynxx team**. It ships a complete example feature (widget management with CRUD pages and API routes), authentication wiring, and a small reusable UI kit, so generated applications start from a working, opinionated foundation.

## Features

- **Next.js 15** with the App Router and Turbopack
- **React 19** with TypeScript (strict)
- **Tailwind CSS 4** for utility styling and **MUI 7** for rich components
- **Authentication scaffolding**: `AuthContext`, `ProtectedRoute`, token-aware service layer
- **Example feature end to end**: widget list, detail, create and edit pages backed by `/api/widgets` route handlers
- **Reusable UI kit**: Button, Input, Select, Modal and Table components under `src/components/ui`

## Getting Started

```bash
npm install
npm run dev
```

Open [http://localhost:3000](http://localhost:3000) in your browser.

## Project Structure

```text
src/
├── app/                  # App Router segments
│   ├── page.tsx          # Home (feature cards)
│   ├── layout.tsx        # Root layout + AuthProvider
│   ├── widgets/          # Example feature pages (list, [id], new, edit)
│   └── api/widgets/      # Route handlers for the example feature
├── components/
│   ├── ui/               # Shared presentational components
│   └── ProtectedRoute.tsx
├── contexts/             # AuthContext
├── lib/                  # auth middleware helpers
├── services/             # Typed API clients (auth, widgets)
└── types/                # Shared TypeScript types
```

## Conventions

The authoritative conventions document consumed by the Wynxx code-generation agents is [archetype.md](archetype.md) — read it before adding features so the generated code stays consistent with the architecture (pages → services → API routes, no fetch calls inside components, DTO types under `src/types`).

## Scripts

| Command | Purpose |
| --- | --- |
| `npm run dev` | Development server (Turbopack) |
| `npm run build` | Production build |
| `npm run start` | Serve the production build |
| `npm run lint` | ESLint |

---

Built by the Wynxx System Modernization Team.
