import {makeAccounts} from './accounts.mjs';
import {makeUploader} from './upload.mjs';

export const {listAccounts, openAccount, setDefault, addAccount, identifyExisting} = makeAccounts();
export const {uploadBackup, uploadToFolder} = makeUploader({openAccount});
export {PublicError} from './storage.mjs';
