<p align="center"><img src="docs/icons/odak.svg" width="96" alt="Odak app icon"></p>

<h1 align="center">Odak</h1>

<p align="center"><b>Block what distracts you, set limits and see where your time goes.</b></p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B-5BD6A6?logo=android&logoColor=white" alt="Android 13 or later">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-9B9BF5?logo=kotlin&logoColor=white" alt="Built with Kotlin and Jetpack Compose">
  <img src="https://img.shields.io/badge/no%20ads-no%20account-F2A65A" alt="No ads, no account">
</p>

Odak is a free app and site blocker for Android 13 and later. It blocks apps, websites and words, sets daily limits, runs focus sessions and shows your screen time. It can also block just the Shorts, Reels and "For you" feeds and leave the rest of YouTube, Instagram and X working. No account, no ads, no analytics.

<p align="center">
  <img src="docs/screenshots/today.png" width="180" alt="Today: active blocks, focus timer, screen time and limits">
  <img src="docs/screenshots/block-screen.png" width="180" alt="Block screen shown over a blocked app">
  <img src="docs/screenshots/focus.png" width="180" alt="A running focus session">
  <img src="docs/screenshots/summary.png" width="180" alt="Summary: daily average screen time over the last week">
</p>

The screenshots use sample data.

## Block the feed, keep the app

Often the problem is not the app but one part of it. Odak removes that part and leaves the rest working, so you can still watch a video you searched for, answer a message or read the people you follow.

<table>
<tr>
<td width="210"><img src="docs/screenshots/feeds.png" width="180" alt="Short videos and feeds: YouTube Shorts, Instagram Reels, X For you and X video scrolling, all blocked"></td>
<td>

**YouTube Shorts**<br>Leaves the Shorts player as soon as it opens.

**Instagram Reels**<br>Leaves the Reels player as soon as it opens.

**X "For you"** (experimental)<br>Covers the feed and switches you to the Following tab.

**X video scrolling** (experimental)<br>Plays the video you opened, and closes it when you swipe to the next one.

Each one has its own switch under Blocks > **Short videos and feeds**. Block it all the time, or only during focus sessions and schedules.

</td>
</tr>
</table>

## How people use it

<table>
<tr>
<td width="210"><img src="docs/screenshots/blocks-always.png" width="180" alt="The Always list with apps, sites and short videos"></td>
<td>

### "I never want to open Instagram"

Blocks > **Always** > Add an app > Instagram.

Opening it now shows the block screen with your own message and, if you like, a button to an app you would rather use.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/blocks-focus.png" width="180" alt="The During focus list, blocked until 18:00"></td>
<td>

### "X is fine in the evening, but not while I work"

Blocks > **During focus** > Add an app > X, then add a schedule such as *Work hours, Mon–Fri 09:00–18:00*.

X opens normally outside those hours. The same list is also blocked whenever you start a focus session by hand.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/app-rule.png" width="180" alt="Limits for one app: time per day, opens per day, opens per hour"></td>
<td>

### "I need YouTube, just less of it"

Tap YouTube in the list and set 30 minutes or 10 opens a day. You get a notification at 50% and 90% of a daily limit.

Combine it with the **YouTube Shorts** switch, and the time you do spend goes to videos you chose.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/break-screen.png" width="180" alt="Break screen: a countdown and how much longer than usual this visit was"></td>
<td>

### "I opened X for a minute and half an hour went by"

Blocks > **Smart breaks**, then switch on the apps Odak suggests.

Odak learns how long you usually stay in an app. When you go well past that, it warns you 2 minutes ahead and closes the app for 10 minutes. The page shows how many breaks you would have had last week before you turn it on.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/morning-screen.png" width="180" alt="Morning focus screen: good morning, a countdown and an app to open instead"></td>
<td>

### "I check my phone before I am out of bed"

Today > **Schedules** > **Morning focus**.

The first time you unlock the phone after sleeping, the *During focus* list stays blocked for 15 minutes. Everything else opens as usual. Choose the length, the hours and the days.

For the evening, Odak works out when you usually put the phone down and suggests a schedule that starts a little earlier.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/strict.png" width="180" alt="Strict mode: emergency unlock and what is locked"></td>
<td>

### "I know I will cheat"

Turn on **Strict mode**. While a focus session or schedule is running you cannot end it, remove blocks, loosen limits or uninstall Odak.

For emergencies, choose a 10-minute wait, typing out a long paragraph, or no way out at all.

</td>
</tr>
<tr>
<td width="210"><img src="docs/screenshots/insights.png" width="180" alt="Insights with the All, Going well, Watch out and Good to know filters"></td>
<td>

### "Is it working?"

**Summary > Insights** compares this week with the one before, then points out what is going well and what to watch out for. *Since Odak* compares your screen time before and after installing.

</td>
</tr>
</table>

### More screens

<p align="center">
  <img src="docs/screenshots/breaks.png" width="180" alt="Smart breaks: a preview of last week and the chosen apps">
  <img src="docs/screenshots/schedules-suggestion.png" width="180" alt="Schedules: Morning focus, a suggested time before bed, Work hours and Study">
  <img src="docs/screenshots/summary-apps.png" width="180" alt="Time per app and per category">
  <img src="docs/screenshots/summary-hours.png" width="180" alt="Usage by hour and a weekly heat map">
  <img src="docs/screenshots/app-detail.png" width="180" alt="Details for a single app">
</p>

## Features

<table>
<tr><td width="58"><img src="docs/icons/feeds.svg" width="42" alt=""></td><td><b>Short videos and feeds</b><br>YouTube Shorts, Instagram Reels, the X "For you" tab and X video scrolling, with the rest of the app left alone</td></tr>
<tr><td width="58"><img src="docs/icons/apps.svg" width="42" alt=""></td><td><b>Apps</b><br>Always blocked, or only during focus sessions and schedules</td></tr>
<tr><td width="58"><img src="docs/icons/limits.svg" width="42" alt=""></td><td><b>Limits</b><br>Minutes per day, opens per day, opens per hour</td></tr>
<tr><td width="58"><img src="docs/icons/breaks.svg" width="42" alt=""></td><td><b>Smart breaks</b><br>A break of 10, 20 or 40 minutes when you stay in an app much longer than you usually do</td></tr>
<tr><td width="58"><img src="docs/icons/sites.svg" width="42" alt=""></td><td><b>Sites and words</b><br>A DNS filter for every browser, plus an address bar check in Chrome, Brave, Edge, Firefox, Samsung Internet, Opera and DuckDuckGo</td></tr>
<tr><td width="58"><img src="docs/icons/focus.svg" width="42" alt=""></td><td><b>Focus sessions and schedules</b><br>Sessions of 5 minutes to 5 hours, and blocks that start by themselves at set times or when you wake up</td></tr>
<tr><td width="58"><img src="docs/icons/strict.svg" width="42" alt=""></td><td><b>Strict mode</b><br>Keeps you from ending a session, removing blocks or loosening limits while it runs</td></tr>
<tr><td width="58"><img src="docs/icons/summary.svg" width="42" alt=""></td><td><b>Summary</b><br>Screen time, hours, habits, per-app details and insights</td></tr>
</table>

## Install

1. Download the APK from [Releases](https://github.com/emirhanusta/odak/releases) and open it on your phone. Allow your browser or file manager to install unknown apps if asked.
2. Open Odak and follow the Setup page.
3. If the accessibility switch is grey, Android has locked it because the app does not come from a store. Go to Settings > Apps > Odak > ⋮ > **Allow restricted settings**, then try again. The menu item appears only after you have tapped the grey switch once.

## Permissions and privacy

Usage data, blocks and settings are stored only on your phone. Odak has no server.

| Permission | Why |
|---|---|
| Accessibility service | Notices when a blocked app, feed or address opens, and shows the block screen |
| Usage access | Screen time, limits, smart breaks, the bedtime suggestion and the summary |
| VPN | A filter that runs on the phone and handles DNS lookups only. While it is on, lookups that are not blocked go to Cloudflare (1.1.1.1) or Google (8.8.8.8) DNS. |
| Notifications | Limit and break alerts, and the notice that keeps the service running |
| Battery exception | Keeps the phone from stopping Odak in the background |
| Device admin (optional) | Makes Odak harder to uninstall in strict mode |

## Known limits

- Android keeps detailed usage data for only a few days. Odak saves a summary every day, so the monthly view fills in over time.
- The DNS filter is bypassed when Private DNS is set to a specific server, or when a browser uses its own secure DNS provider. The address bar check still works.
- Only one VPN can run at a time on Android, so the site filter cannot run together with another VPN app.
- Feed blocking depends on the layout of the other apps and can break when they change. The X blocks are experimental, and the "For you" block works only when X is set to English or Turkish.
- Waking up is recognised by a pause of at least 3 hours. If you unlock the phone and go back to sleep, the morning focus is used up for that day.
- Schedules apply to the whole *During focus* list. There is no separate list per schedule.

## Build

Requires JDK 17 and the Android SDK.

```bash
./gradlew testDebugUnitTest assembleDebug
```

A release build is signed when `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) is present; neither it nor the keystore is in this repository.

The tests draw every page. The screenshots above come from `EnglishScreensTest`, which writes them to `app/build/readme`; `python3 tools/readme_screenshots.py` then puts them into phone frames.

### Adding a language

Copy `app/src/main/res/values/strings.xml` to `values-<code>/strings.xml`, translate it, then add the code to `res/xml/locales_config.xml` and to `LanguageSection` in `SettingsScreen.kt`.

Built with Kotlin and Jetpack Compose. Most app icons in the screenshots are drawn with [Font Awesome Free](https://fontawesome.com/license/free) glyphs; the names and logos belong to their owners.
