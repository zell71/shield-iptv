# IPTV app for the Shield: project plan

Plan dated 23 December 2026. The working copy lives in a Claude Doc; this file is a snapshot of it.

## Goals and scope

Build a personal Android TV app for the NVIDIA Shield that pairs a Plex-style home screen and a readable guide grid with tidy channel categories, with no paywalled features.

- **Home screen like UHF:** opens on a Live now banner, then rows for what you watched last, your favourite channels with what’s on, your most-watched channels, and trending movies and series.
- **A guide grid you can read:** channels down, time across, with logos and catch-up markers, like UHF’s guide.
- **Categories that make sense:** the provider’s long, messy category list cleaned up, with the HD, RAW, HEVC and 4K copies merged and room for your own groups.
- **Your sources, refreshed for free:** several IPTV providers, including Xtream logins, with the playlist and guide refreshed every time the app opens.
- **On demand with discovery:** browse the provider’s movies and series, with Trending and Popular rows like Plex and Overseerr.

**In scope:** Android TV on the Shield (Google TV and other Android TV boxes should work too). **Out of scope for now:** iPhone and iPad, since UHF already covers them. UHF and TV Mate are references for the features you like; the app is built from scratch, not copied or reverse engineered.

## Features

The first version (MVP) is a working live TV app you’d use daily; on-demand discovery and extras come after.

| Feature | MVP | Later |
| --- | --- | --- |
| Add several sources (Xtream login, M3U link, separate guide link) | Yes |  |
| Refresh playlist and guide every time the app opens | Yes | Background refresh on a timer |
| Live channels by category, with search | Yes |  |
| Category cleanup: tidy names, merge HD, RAW, HEVC and 4K copies, hide and reorder | Yes | Your own groups, rename categories |
| Quality picker on a merged channel, with a default you set | Yes |  |
| Full-screen player with channel up/down and a mini guide | Yes | Picture-in-picture |
| Guide grid (channels down, time across) | Yes | Filter the guide by your groups |
| Favourites | Yes |  |
| Home: Live now banner, Continue watching, Favourite channels with what’s on, Most watched | Yes | Choose and reorder the home rows |
| On-demand movies and series: Continue watching, Recently added, category rows |  | Yes |
| Resume on-demand where you stopped |  | Yes |
| Trending top 10, Popular and Coming soon rows (TMDB) |  | Yes |
| Trakt lists as extra rows |  | Yes |
| Catch-up (replay past shows), where the provider supports it |  | Yes |
| Reminders for upcoming shows |  | Yes |

## How each feature works

Everything comes from three places: your provider’s Xtream API, its XMLTV guide, and TMDB for what’s popular. Your watch history never leaves the Shield.

### Xtream sources

Each call goes to `player_api.php` on the provider’s server with your username and password, plus an `action`.

| Call | What it gives the app |
| --- | --- |
| No action | Account status, expiry date, allowed connections, server time zone |
| `get_live_categories`, `get_live_streams` | Channels: id, name, logo, guide id, whether catch-up is on |
| `get_vod_categories`, `get_vod_streams` | Movies: id, name, poster, rating, date added, TMDB number (`tmdb`) |
| `get_vod_info` | One movie’s plot, cast, backdrop, trailer, TMDB number (`tmdb_id`) |
| `get_series`, `get_series_info` | Series, seasons and episodes, each usually with a TMDB number |
| `get_short_epg` | Now and next for one channel, handy for the mini guide |
| `xmltv.php` | The full guide as XMLTV |

Playback links follow a fixed pattern: `/live/<user>/<pass>/<id>.m3u8` (or `.ts`), `/movie/<user>/<pass>/<id>.<ext>` and `/series/<user>/<pass>/<id>.<ext>`. Plain M3U sources work too: the app reads each channel’s `tvg-id`, `tvg-logo` and `group-title`, with a separate guide link.

### Refresh on every launch

The app opens straight away on the last saved data, then refreshes in the background and swaps the new data in. It fetches account info, channel, movie and series lists, and the guide at the same time. A setting can skip the refresh if it ran in the last few minutes, so restarting the app doesn’t hammer the provider.

Guides can run to tens of megabytes, so the app reads the XMLTV file as a stream (gzip too) and keeps only a window, such as 6 hours back to 3 days ahead. Each programme links to a channel by matching its `channel` attribute to the channel’s guide id.

### Guide grid

Channels run down the left, 30-minute slots run across, and the remote moves between programmes. XMLTV times carry their own time offset, so the app converts them to the Shield’s time zone. Only the rows on screen are drawn, which keeps a few thousand channels smooth.

### Channel categories

Providers send categories as raw names like “UK| GENERAL HD/RAW” and “UK| NEWS hevc”, with the same channels repeated for each quality, and the app shows them as one huge flat grid. The app cleans them up as it imports:

- **Tidy names:** strip country prefixes such as “UK|” and the small quality tags, so “UK| NEWS hevc” shows as News. The tags are often special superscript characters, so the app normalises the text first.
- **Merge quality copies:** categories and channels that differ only by HD, RAW, HEVC, 60fps or 4K become one, with a quality picker on the channel.
- **Hide, reorder, rename:** hide categories you never use and put the rest in your order.
- **Your own groups:** build groups like Sport or Kids from channels across categories and sources.
- **Country as a filter:** the prefix becomes a filter at the top rather than part of every name.

The rules are saved for each source, so a refresh keeps your changes. Channels are matched by their id, with the cleaned name as a fallback when a provider renumbers.

### Home rows from watch history

Each time you play something, the app logs what it was, when you started and stopped, and how far you got. The rows come from that log:

- **Continue watching:** movies and episodes stopped between 5% and 95% of the way through, newest first.
- **Most watched:** live channels ranked by minutes watched in the last 30 days, with recent viewing counting more.
- **On next on your channels:** the current and next show on your favourites and most-watched channels, from the guide.
- **Recently watched:** the last channels you opened.

Above the rows sits a Live now banner that cycles through what’s on your favourite channels, with a Watch live button. The Movies and Series tabs get their own Continue watching and Recently added rows, then the provider’s categories as rows of posters with ratings.

### Popular and Trending rows (TMDB)

Xtream doesn’t send any popularity data, but most movies and series in its lists carry a TMDB number. That makes TMDB, the same source Plex and Overseerr use, the likely way UHF builds these rows, and the way this app will.

1. Fetch TMDB’s lists: trending movies and TV this week, popular movies and TV, and upcoming movies for Australia.
2. Keep only the titles your provider has, matched on TMDB number, in TMDB’s order.
3. Where a provider leaves the TMDB number blank or at 0, match on a cleaned-up title and year with TMDB’s search, and save the result.

TMDB is free for non-commercial use. It needs your own API key, and the app must credit TMDB with its logo and notice in an About screen.

UHF’s own release notes say it builds these rows from Trakt lists and TMDB feeds, matched to your playlist, which backs this up. Trakt lists can come later as a second feed, matched the same way, with a free Trakt API app.

## Tech stack

Kotlin with Compose for TV and Media3 holds up: both are Google’s current, stable choices for Android TV apps, and Compose for TV replaces the older Leanback library.

| Part | Choice | Why |
| --- | --- | --- |
| Language | Kotlin | Google’s default for Android |
| UI | Jetpack Compose with Compose for TV (`tv-material` 1.1.0, May 2026) | Remote focus handling, TV cards and carousels. Use standard Compose lazy lists, since the TV-only ones are deprecated |
| Player | Media3 ExoPlayer (1.10, Mar 2026) | Plays HLS, MPEG-TS, MP4 and MKV, uses the Shield’s hardware HEVC decoding, and can pass Dolby audio through to a soundbar |
| Networking | OkHttp, Retrofit, kotlinx.serialization | Lenient parsing, since Xtream fields switch between numbers, strings and blanks |
| Database | Room (SQLite) | Channels, guide, history and fast full-text search |
| Background work | Kotlin coroutines and WorkManager | Parallel refresh on launch, timed refresh later |
| Images | Coil | Logos and posters with a disk cache |
| Secrets | Android Keystore with encrypted DataStore | Keeps provider logins and API keys encrypted on the Shield |

For older audio formats some channels use, the Media3 FFmpeg audio extension can be added later if a channel plays with no sound.

## Data and your logins

Everything lives in a local database on the Shield, and your Xtream username and password stay on the device only.

- **Logins:** typed in on the Shield, stored encrypted with Android Keystore, and never put in the code, the repository, logs or this doc. The TMDB key is kept the same way.
- **Links carry the password:** Xtream playback links include your username and password, so the app never logs or shares them.
- **Connection limits:** the app stops one stream before starting the next, so it stays inside your plan’s allowed connections.
- **What’s stored:** sources, categories and your cleanup rules, channels, guide programmes, movies, series and episodes, favourites, watch history, and saved TMDB matches.
- **Size:** the guide keeps only its window (about 3 days ahead), and history older than 90 days is trimmed.
- **Backup:** settings, favourites and category rules can be exported to a file without the logins.

## Build plan

Six phases take it from a blank project to the full app, with a usable live TV app at the end of phase 3.

1. **Set up:** create the Android Studio project and sideload a test build to the Shield over the network.
2. **Sources and live playback:** add an Xtream source, import categories and channels, play a channel, flip channels with the remote, and apply the category cleanup.
3. **Guide and home:** read the XMLTV guide, build the guide grid and mini guide, refresh on launch, log watch history, and add the Live now banner, favourites and home rows.
4. **On demand:** Movies and Series tabs with Continue watching, Recently added, category rows and resume.
5. **Discovery:** TMDB Trending, Popular and Coming soon rows, matched to your provider, then Trakt lists.
6. **Polish:** catch-up, more than one source at a time, your own groups, a timed background refresh and reminders.

## Your steps and open questions

A few setup steps are yours, and some choices are yours to make before phase 2.

**Steps for you**

- [ ] Install Android Studio on your computer.
- [ ] On the Shield, turn on Developer options and Network debugging so test builds can be installed.
- [ ] Create a private GitHub repository for the code when you’re ready to start.
- [ ] Before phase 5, make a free TMDB account and request an API key, and a Trakt API app if you want Trakt lists.

**Open questions**

- What exactly bugs you about the categories: the names, the quality copies, how many there are, or how they’re laid out?
- Does your provider’s guide come from its own `xmltv.php`, or a separate guide link?
- With several sources, should the same channel be merged across them, or kept apart under each source?
- Should Coming soon show only titles your provider already has, or upcoming releases too?
- Does your provider offer catch-up on any channels?
- How do you want to build it: me writing the code in your repository with you testing on the Shield, or you coding with my help?

## Sources

- [Xtream Codes API fields, including TMDB numbers](https://pkg.go.dev/github.com/kludgarr/go.xtream-codes)
- [How IPTV players use the Xtream API, M3U and XMLTV](https://ourcodeworld.com/articles/read/5408/how-iptv-players-work-xtream-codes-api-m3u-playlists-xmltv-epg-explained)
- [TMDB API FAQ: free non-commercial use and attribution](https://developer.themoviedb.org/docs/faq)
- [Compose for TV releases](https://developer.android.com/jetpack/androidx/releases/tv)
- [Media3 1.10 release notes](https://android-developers.googleblog.com/2026/03/media3-110-is-out.html)
- UHF screenshots you sent on Dec 23, used as a layout reference only
