# SecureScan AI  Frontend

## Requirements
- Node.js 20 or newer
- npm
- Spring Boot backend running at http://localhost:8080 (unless configured otherwise)

## Run locally
1. Extract this ZIP.
2. Open a terminal in the `SecureScanAI-Frontend` folder (the folder containing package.json).
3. Install dependencies:

   npm install

4. Create a `.env` file in this folder if your backend is not running at the default URL:

   VITE_API_BASE_URL=http://localhost:8080

5. Start Vite:

   npm run dev

6. Open the local URL printed by Vite (usually http://localhost:5173).

## Included updates
- Complete React application component
- Original application stylesheet restored
- Scan-in-progress animation styling
- AI explanation Markdown rendering
- React Router setup in main.jsx
- API service and integration notes

## Backend note
Some frontend features require backend endpoints documented in `BACKEND_CHANGES_REQUIRED.md`, including repository listing and profile/password operations. Apply those backend changes if those features are not already implemented.

## Important
`node_modules` is intentionally not included. Run `npm install` after extracting the ZIP.
<!-- Security Auditor PR synchronization webhook test -->
<!-- Testing automated PR rescan -->
