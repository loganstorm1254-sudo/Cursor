# Photo Bank dash

Static upload page for Photo Bank. The page finds the storage phone from the PIN, or from the cloud link shown on that phone, and uploads photos and videos to it.

## Cloudflare Pages

This machine is not logged in to Cloudflare, so a permanent Pages deploy needs a Cloudflare login.

```bash
npx wrangler pages deploy public --project-name photo-bank-dash
```

A temporary Cloudflare deploy of the same files:

```bash
npx wrangler deploy --temporary
```

The bank phone must be running Photo Bank 1.0.3. Uploads stay on that phone. The dash only sends the files.
