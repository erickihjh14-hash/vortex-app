// Preload for the embedded Node 18 runtime in the Vortex APK (nodejs-mobile).
// Runs via --require before the bundled ESM server starts.
if (typeof globalThis.File === 'undefined') {
  const { Blob } = require('buffer');
  globalThis.File = class File extends Blob {
    constructor(parts, name, options) {
      super(parts, options);
      this.name = String(name);
      this.lastModified = (options && options.lastModified) || Date.now();
    }
  };
}
if (typeof globalThis.crypto === 'undefined') {
  globalThis.crypto = require('crypto').webcrypto;
}
