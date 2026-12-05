# Recovery Master website

Static site (`index.html`, `styles.css`, `app.js`, `favicon.svg`) served by a Cloudflare Worker (`worker.js`) from a KV namespace bound as `SITE`.

- Live: https://recovery-master.muk7tm-github.workers.dev
- The APK is stored in KV under `/download/RecoveryMaster.apk`.
- Design file: https://www.figma.com/design/q6IlJJJmcTbkrLSwViT9Pe

## Updating the site or the APK

1. Bind a temporary `UPLOAD_TOKEN` secret to the Worker.
2. Upload each changed file:
   `curl -X PUT -H "x-upload-token: $TOKEN" --data-binary @index.html https://recovery-master.muk7tm-github.workers.dev/__upload/index.html`
3. Delete the `UPLOAD_TOKEN` secret. While it is unbound, `/__upload/` returns 404.

No build step: plain HTML, CSS and JavaScript, light theme only, IBM Plex Sans and Mono.
