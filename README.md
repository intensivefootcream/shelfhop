<p align="center"><img src="docs/images/banner.png" alt="ShelfHop: all your Audible libraries, US, UK and more, in one list" width="100%"></p>

<p align="center">
  <a href="https://github.com/intensivefootcream/shelfhop/releases/latest"><img alt="Download APK" src="https://img.shields.io/github/v/release/intensivefootcream/shelfhop?label=Download%20APK&color=7C5CFF"></a>
  <a href="#get-it"><img alt="Platforms: Android and web" src="https://img.shields.io/badge/platforms-Android%20%7C%20web-5B3BE0"></a>
  <a href="#compatibility"><img alt="Android 10 and newer" src="https://img.shields.io/badge/Android-10%2B-3DDC84"></a>
  <a href="#build-from-source"><img alt="APK about 100 KB" src="https://img.shields.io/badge/APK-~100%20KB-FFC24B"></a>
  <a href="#permissions-and-privacy"><img alt="No ShelfHop server" src="https://img.shields.io/badge/server-none-informational"></a>
</p>

**One list for every Audible country store you've bought from. Tap a book and it plays, without signing out and back in.**

## The problem

Audible runs a separate store, a "marketplace", for each country: audible.com, audible.co.uk, audible.de and so on. If you've lived in more than one country, or bought in the US and the UK store, your books are split across them.

- **The Audible app shows one store at a time.** To reach the other store's books you sign out, pick the other marketplace and sign back in ([Audible help: change your marketplace](https://help.audible.com/s/article/change-your-marketplace)).
- **Moving your account doesn't merge anything.** Your marketplace follows your country of residence, migrating has eligibility rules, and credits don't carry over ([Audible UK help: update your country marketplace](https://help.audible.co.uk/s/article/update-your-country-marketplace)).
- **Books bought in one store play only from that store**, so listeners end up switching back and forth or buying a book twice ([listeners describing this on r/audible](https://www.reddit.com/r/audible/comments/1k40dj0/accessing_other_countries_books/)).

## The fix

You sign in once, on Amazon's own page. One Audible sign-in is accepted by every country store, so ShelfHop asks each store for its part of your library and merges the lists on your phone. The same book bought in two stores shows once, with both flags.

**Play** opens that store's own Audible web player for that book. Each country's player stays signed in, side by side.

```mermaid
flowchart LR
    A[You sign in once<br>on Amazon's page] --> B[ShelfHop registers<br>as one of your devices]
    B --> C1[audible.com<br>library]
    B --> C2[audible.co.uk<br>library]
    B --> C3[...every other<br>store]
    C1 --> D[One merged list<br>on your phone]
    C2 --> D
    C3 --> D
    D -->|Play| E[That country's<br>Audible web player]
    D -->|Export| F[Web viewer on any<br>computer or iPhone]
```

## What makes it different

| | Typical setup | ShelfHop |
|---|---|---|
| Books from several country stores | One store visible at a time | All stores in one list |
| Same book in two stores | Two entries, each in its own store | One entry with both flags |
| Listening to a book from another store | Sign out, switch marketplace, sign in | Tap **Play** |
| Seeing your library on a computer or iPhone | Sign in to each country's website | Open one exported file in the web viewer |
| Where the merging happens | | On your device. No ShelfHop server, no tracking |

## Get it

| Platform | How | Link | Status |
|---|---|---|---|
| **Android** 10+ | Sideload the APK | [Latest release](https://github.com/intensivefootcream/shelfhop/releases/latest) | Working build; see [Compatibility](#compatibility) |
| **Web** (iPhone, iPad, Mac, Windows, Chromebook) | Add the ShelfHop bookmark, tap it on each Audible site you're signed in to | [intensivefootcream.github.io/shelfhop](https://intensivefootcream.github.io/shelfhop/) | Preview: tested against sample Audible pages, not yet a real account |

No Android needed for the web version. A web page can't sign in to Audible by itself without a server, so the **ShelfHop bookmark** runs on Audible's own website, where you're already signed in. It reads your library pages there and hands the list to the ShelfHop page in your browser.

## Previews

| Library | Book in two stores | First start |
|---|---|---|
| <img src="docs/images/preview-library.png" width="260" alt="Merged library list"> | <img src="docs/images/preview-details.png" width="260" alt="Book with a UK and a US copy"> | <img src="docs/images/preview-welcome.png" width="260" alt="Welcome screen"> |
| One list, flags show the stores | Play from either store | Sign in once |

*Android previews are drawn from the app's exact text and colours with made-up sample books, not screenshots from a phone. The web viewer screenshot below is the real page.*

<p align="center"><img src="docs/images/web-viewer.png" width="300" alt="ShelfHop web viewer on a phone, showing sample books"></p>

## Install

### Android

1. On your phone or tablet, open the [latest release](https://github.com/intensivefootcream/shelfhop/releases/latest) and tap **ShelfHop.apk**.
2. When asked, allow your browser to install apps (**Settings → Apps → your browser → Install unknown apps**).
3. Open ShelfHop and tap **Sign in with Amazon / Audible**.
4. Pick the country where you sign in to Amazon, then sign in on Amazon's page (including any 2-step code).
5. ShelfHop reads every store and shows your merged library.

If Play Protect warns about an unknown app, tap **More details → Install anyway**. ShelfHop isn't on Google Play.

### Web (no Android needed)

1. Open [intensivefootcream.github.io/shelfhop](https://intensivefootcream.github.io/shelfhop/).
2. **Add the bookmark, once.** Computer: drag the yellow **📚 ShelfHop** button to your bookmarks bar. iPhone/iPad: tap **Copy bookmark code**, bookmark the page, then edit that bookmark and paste the code over its address.
3. Open your Audible site (audible.com, audible.co.uk, …), signed in, and tap the bookmark. Tap **Add to ShelfHop**.
4. Repeat step 3 on each country's Audible site. The books are merged in the ShelfHop page and stay in that browser.

Android app users can still open the app's export file (**⋮ → Export for the web viewer**) on the page.

## Permissions and privacy

| Permission | Why | Required |
|---|---|---|
| Internet | Sign in at Amazon, read your library from Audible, load covers, open Audible's player | Required |
| Foreground service (media playback) | Keeps Audible's player playing with the screen off. Runs only while the player is open, with a notification | Required for background listening |

**Privacy note.** ShelfHop talks only to Amazon and Audible, straight from your device; there is no ShelfHop server, no analytics and no ads. You type your password only into Amazon's own sign-in page. What ShelfHop keeps is the device key Amazon gives it, encrypted with a key held in your phone's Android Keystore, plus a copy of your library list. Backups are switched off, so neither leaves the phone. The export file for the web viewer holds book titles and progress only, no sign-in data, and the web viewer keeps it in your browser and uploads it nowhere. Signing out removes ShelfHop from your Amazon devices.

ShelfHop is not made by or affiliated with Audible or Amazon. Audible has no public API, so ShelfHop signs in the way Audible's own apps do, like other open-source Audible library tools. Audible can change this at any time.

## Usage

- **Search** finds title, author, narrator and series, accents ignored.
- **Store filter**: all stores, *In more than one store*, or one country.
- **Sort**: recently bought, title, author and series, or longest first. **Hide finished books** keeps the list short.
- **Tap a book** for its stores, progress in each, and where you left off (Audible saves the spot from every device). **Play** opens Audible's web player for that store; **Store page** opens the book in that store.
- **⋮ menu**: Sync now, Accounts (add a second Amazon login, sign out), Stores to check, Export for the web viewer, and **Play in my browser instead** if you prefer your browser to ShelfHop's built-in player.
- **Continue where you left off:** if you listened in the Audible app, ShelfHop's player shows *Left off at …* and jumps there when you press play. **Jump there** does it by hand.
- The library syncs by itself when you open ShelfHop and it's more than 12 hours old.

## Troubleshooting

<details>
<summary>Amazon's sign-in page keeps asking again, or shows an error</summary>

Make sure you picked the country where your Amazon account lives (for most people that's where you first bought on Audible). Complete any puzzle or 2-step code on the page. If it still fails, try again later: Amazon sometimes slows down new device sign-ins.
</details>

<details>
<summary>A country I know I bought from is missing</summary>

Open **⋮ → Stores to check** and make sure it's ticked, then **Sync now**. If you have a **separate** Amazon login for that country, add it under **⋮ → Accounts → Add account**.
</details>

<details>
<summary>Play shows Audible's sign-in or "open in app" page</summary>

Sign in on that page once; ShelfHop remembers it. If the in-app player still doesn't play, switch to **⋮ → Play in my browser instead** and use Chrome or Samsung Internet. If your browser shows the mobile site, turn on **Desktop site** in its menu.
</details>

<details>
<summary>Playback stops when the screen turns off (Samsung)</summary>

Go to **Settings → Apps → ShelfHop → Battery** and choose **Unrestricted**. Also check that ShelfHop isn't under **Battery → Background usage limits → Sleeping apps**.
</details>

<details>
<summary>The bookmark says "No books found" or misses books</summary>

The bookmark reads Audible's library web pages. If Audible changes those pages, it may stop working until ShelfHop is updated. Please open an issue. Use the Safari tab you collected in, not a ShelfHop icon on the home screen: the two keep separate storage on iPhone.
</details>

<details>
<summary>The same book shows twice</summary>

Books are matched on title and first author. If the two stores spell them differently (for example a different subtitle style), they stay separate.
</details>

<details>
<summary>"Could not reach any Audible store"</summary>

Check your connection and try **Sync now**. If it keeps failing, sign out and in again under **⋮ → Accounts**. Audible may have changed something; please open an issue.
</details>

## Build from source

### Android

Requirements: JDK 17, Gradle 8.14.3 and the Android SDK (platform 35, build-tools 35.0.0).

```bash
gradle :app:testReleaseUnitTest   # offline tests
gradle :app:assembleRelease       # app/build/outputs/apk/release/
```

Release signing reads `SHELFHOP_KEYSTORE`, `SHELFHOP_KEYSTORE_PASSWORD` and `SHELFHOP_KEY_ALIAS` from the environment, and falls back to the debug key. No key is stored in this repository. GitHub Actions builds the APK on every push to `main`.

### Web viewer

No build step. Serve the `web/` folder with any static server, e.g. `python3 -m http.server -d web`. The `pages.yml` workflow publishes it to GitHub Pages (Settings → Pages → Source: **GitHub Actions**).

### How the code is organised

| Path | What it does |
|---|---|
| `app/src/main/java/app/shelfhop/Audible.java` | Amazon sign-in (PKCE), device registration, signed library requests, token refresh, sign-out |
| `.../Market.java` | The 11 Audible country stores, player and store links |
| `.../Library.java` | Merging stores into one list, search, filters, the JSON cache and export format |
| `.../MainActivity.java` | The library screen, book details, menus (UI built in code) |
| `.../SignInActivity.java` | Amazon's sign-in page in a WebView; picks up the one-time code |
| `.../PlayerActivity.java` | Audible's web player for one book; DRM permission only for Audible |
| `.../PlaybackService.java` | Foreground service that keeps the player alive with the screen off |
| `.../Vault.java` | Sign-in keys encrypted with an Android Keystore key; settings |
| `.../Covers.java` | Cover pictures with a memory and disk cache |
| `web/index.html` | The web page: merged list, search, bookmark setup guide, merging what the bookmark sends |
| `web/collect.js` | The bookmark's code: reads one Audible store's library pages while you're signed in |
| `.github/workflows/build.yml` | Tests and APK build on every push |

## Compatibility

| | Status |
|---|---|
| Android 10 to 16 (minSdk 29, targetSdk 35) | Builds and passes offline tests in CI |
| Real sign-in and library reading against Audible | **Not yet tested on a real device or account** at release time |
| Audible web player inside the app | **Not yet tested**: it depends on Audible's site working in Android's WebView |
| Jumping to your last spot | **Not yet tested** on a real book; the spot itself comes from Audible's own saved position |
| Phones and tablets, portrait and landscape, Samsung DeX | 1 to 3 columns of books by screen width; search and filters on one row when there is room. Not yet tried on a device |
| Web page | Tested in headless Chromium at phone and tablet sizes |
| Bookmark | Tested against sample pages built like Audible's library pages; **not yet on a real Audible account** |

## Licence

MIT © intensivefootcream. See [LICENSE](LICENSE).

<p align="center"><img src="docs/images/logo-128.png" width="64" alt="ShelfHop logo"></p>
