# Darslab — Android apps

Two separate apps are built from this repository. Both are small shells: lessons, sign-in and everything else live on the site,
so new content needs no app update. Internet permission only, no tracking.

| Folder | App | Package | For | Opens |
|---|---|---|---|---|
| `app/` | **Darslab TV** | `com.darslab.tv` | phones, Android TV / Google TV, Fire TV | https://darslab.com/tv/ |
| `darslab/` | **Darslab** | `com.darslab.app` | phones and tablets | https://darslab.com/ (the whole site) |

Build: GitHub → Actions → "Darslab Android apps" → Run workflow → download the artifacts `darslab-tv-android` and `darslab-android`.
Signed store builds need the repository secrets `DL_KEYSTORE_B64`, `DL_KEYSTORE_PASS`, `DL_KEY_ALIAS`, `DL_KEY_PASS` (added 24 Nov 2026;
both apps are signed with the same upload key). Never commit the key file.

## Darslab (the whole site) — what the app adds to the page view
`darslab/src/main/assets/app.js` runs on every darslab.com page before the page's own scripts:
- read-aloud buttons use the phone's text-to-speech engine (the page view has no `speechSynthesis`);
- `window.print()` opens Android's print screen; `navigator.share()` and share-card "downloads" open the share sheet;
- links to other sites, Telegram, e-mail and phone numbers open in their own apps; "new tab" links work.

### Store rules (30 Nov 2026)
- **No buying inside the app.** Google Play requires its own billing for digital content; the programmes that allow outside payment
  cover the USA, UK and EEA, not Uzbekistan. So the app hides links to `plus.html` and `yordam.html` and refuses to open them or
  Payme's pages. A Plus member who signs in still gets Plus. Selling Plus in the app = Google Play Billing (not built).
- **No ads inside the app.** AdSense in a page view is only allowed through Google's Mobile Ads SDK (WebView API for Ads), which the
  app does not include, and the app is for children. So the app blocks the AdSense requests and hides the top ad slot (`#adtop`).
  Declare "no ads" in Play Console while this stays so.
- The site can tell the app from a browser by `DarslabApp/1.0` in the user agent or the `dl-app` class on `<html>`.
