# Recovery Master website

Static site (`index.html`, `styles.css`, `app.js`, `favicon.svg`) stored in a Workers KV namespace and served by `worker.js`.

- Live: https://recoverymaster.pages.dev (Cloudflare Pages project `recoverymaster`, with `worker.js` deployed as its `_worker.js` and the KV namespace bound as `SITE`).
- The APK is stored in KV under `/download/RecoveryMaster.apk`.
- The Worker `recovery-master` runs the same code on the same KV namespace. It is only used for uploads, and its workers.dev address is switched off between updates.
- Design file: https://www.figma.com/design/q6IlJJJmcTbkrLSwViT9Pe

## Publishing

**Site files publish automatically.** Every push to the default branch that changes `website/` runs `.github/workflows/website.yml`, which uploads `index.html`, `styles.css`, `app.js`, `favicon.svg` and anything else in this folder to the KV namespace. It needs a `CLOUDFLARE_API_TOKEN` repository secret with only "Workers KV Storage: Edit" permission. You can also run it by hand from the Actions tab ("Publish website" › Run workflow).

**Not automatic:** `worker.js` (redeploy it to the Pages project as `_worker.js` when it changes) and the APK, which isn't in the repo. To replace the APK:

1. Turn on the `recovery-master` Worker's workers.dev address and bind a temporary `UPLOAD_TOKEN` secret to it.
2. `curl -X PUT -H "x-upload-token: $TOKEN" --data-binary @RecoveryMaster.apk https://<worker's workers.dev address>/__upload/download/RecoveryMaster.apk`
3. Delete the `UPLOAD_TOKEN` secret and turn the workers.dev address off again. While no token is bound, `/__upload/` returns 404.

The Pages site reads the same KV namespace, so changes show up at recoverymaster.pages.dev straight away.

No build step: plain HTML, CSS and JavaScript, light theme only, IBM Plex Sans and Mono.
