# GG Deals Tracker

Android home-screen widget that lists every game on your Steam wishlist with its cheapest current price from [GG.deals](https://gg.deals/). Each row has a shop icon, the game name, the discount and the price in euro. The discount turns green when the price is at its all-time low.

The widget is always dark: black background, white text and white [Arcticons](https://github.com/Arcticons-Team/Arcticons) line icons. It starts one row high and resizes to any size, down to 3x1. At one row the deals fill the widget and scroll, with the GG.deals credit, update time and refresh button after the last deal; from two rows up those sit in a header.

Unofficial, not affiliated with GG.deals. Prices come from the [GG.deals API](https://gg.deals/api/).

## Install with Obtainium

1. On the phone, open [this link to add it to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/bttglc/ggdealstracker). Or, in [Obtainium](https://github.com/ImranR98/Obtainium), tap "Add app" and paste `https://github.com/bttglc/ggdealstracker` into the "App source URL" field.
2. Open GG Deals Tracker and fill in:
   - your gg.deals API key, free from [gg.deals/api](https://gg.deals/api/) (sign in, then "Get your API key");
   - your Steam profile link, custom URL name or SteamID64.
3. Make your Steam wishlist public: Steam, Edit profile, Privacy settings, "Game details: Public".
4. Tap "Add widget", or long-press the home screen and add "Wishlist deals".

Tap a row to open the game on gg.deals, the GG.deals header bar to collapse or expand the widget to a single line, the bar underneath to sort (ATL, price, discount, A–Z) or filter (ATL only, All / Official / Steam), and the refresh icon to update now.

## What the widget shows

The GG.deals API returns, per Steam app ID, the lowest current price in official stores, the lowest current price in keyshops, and the historical low of each. It does not say which shop has the price, so the app fills the columns like this:

| Column | Source |
| --- | --- |
| Price | The lower of the official-store and keyshop prices, region Italy (EUR). |
| Icon | Key for a keyshop price. Steam logo when the official-store price equals Steam's own current price for Italy. Shopping basket for any other official store. |
| Discount | `1 - price / regular`, where `regular` is Steam's undiscounted price for Italy from the Steam store API. Empty for games Steam doesn't sell. |
| Green | Price is at or below gg.deals' historical low for the same kind of shop (official store or keyshop). |

Rows are sorted with all-time lows first, then by discount.

The app refreshes every 2 hours (GG.deals updates its prices hourly). The free API key allows 100 games per minute and 1000 per hour, so a wishlist over 100 games takes an extra minute per 100 games to refresh. If the limit is hit, those games keep their previous price and the widget says so.

## Build

The toolchain (JDK 17, Gradle, Android SDK 36) comes from the Nix flake:

```sh
direnv allow            # or: nix develop
gradle testDebugUnitTest assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Release

Push a tag and GitHub Actions builds, signs and publishes the APK as a release:

```sh
git tag v0.2.0 && git push origin v0.2.0
```

The version name comes from the tag (`0.2.0`) and the version code from its numbers (`200`). Releases are signed with the key in `signing/release.jks`, which is gitignored and stored in the repo's Actions secrets (`SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`). Keep a backup of that folder: Android only installs an update signed with the same key, so losing it means uninstalling and reinstalling the app.

## Credits

Price data from [GG.deals](https://gg.deals/).

Widget icons are [Arcticons](https://github.com/Arcticons-Team/Arcticons) by the Arcticons team, licensed [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/): `steam`, `shopping`, `key` and `emoji_anticlockwise_downwards_and_upwards_open_circle_arrows`. They were converted from SVG to Android vector drawables with the stroke width raised from 1 to 2.5 so they stay legible at 18dp. The converted files, `app/src/main/res/drawable/arcticons_*.xml`, are under the same CC BY-SA 4.0 license.

The launcher icon is a price-tag outline drawn for this app in the Arcticons line style (`tools/icon.py`), shipped as transparent mipmap PNGs with no background plate. Its shape follows the "local_offer" icon from [Material Icons](https://github.com/google/material-design-icons) (Apache 2.0).
