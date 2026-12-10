import { Router } from 'express';
import type { Request, Response } from 'express';
import { getSyncState, syncCatalog } from '../services/catalog-sync.js';

export const catalogRouter = Router();

/** GET /api/catalog — current model-catalog sync state (Vortex ships the full catalog free). */
catalogRouter.get('/', (_req: Request, res: Response) => {
  res.json(getSyncState());
});

/** POST /api/catalog/sync — manual "check for updates now". No license or payment involved. */
catalogRouter.post('/sync', async (_req: Request, res: Response) => {
  const sync = await syncCatalog(true);
  res.json({ catalog: getSyncState(), sync });
});
