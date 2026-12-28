import { animeManager, browse, cloner, renamer } from './tools.mjs';
import { config, jobs, quarterly, sync, uploadFolder } from './local.mjs';

export const features = Object.freeze({
  browse,
  renamer,
  cloner,
  'anime-manager': animeManager,
  'upload-folder': uploadFolder,
  sync,
  quarterly,
  config,
  jobs,
});
