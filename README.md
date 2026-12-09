# PhotoDrop

Phone photos → laptop, by date. No WhatsApp, full quality.

- **Phone:** Gallery → select photos → Share → **PhotoDrop** → pick date → sent.
- **Laptop:** https://asjathahamadd-ship-it.github.io/photodrop/ → photos date by date → select → 📋 Copy / 📂 Copy to folder / ⬇ Download.

Login: same username and password as the ADCC QS app.

## Install the phone app
Download the latest APK on your phone:
https://github.com/asjathahamadd-ship-it/photodrop/releases/latest/download/PhotoDrop.apk

## Parts
- `app/` – Android app (Kotlin, no extra libraries)
- `web/` – laptop website (GitHub Pages)
- Storage: Supabase project `adcc-qs`, private bucket `photodrop`, files at `<user>/<YYYY-MM-DD>/<file>`
