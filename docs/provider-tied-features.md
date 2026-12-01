# Features tied to one provider's list

Several features of this port were built and tuned against **one specific
paid IPTV list** (the maintainer's own). They read how that list names and
arranges its content. On another list they can look wrong, find nothing, or
do nothing at all. None of this affects playback of a channel or title: the
worst case is that a convenience feature does not help.

If a feature below misbehaves on your list, that is expected, not a bug in
your list. Open an issue with a **synthetic** sample of the names involved
(`Title [L]`, `Title 4K`, never real channel or title names) and it can be
widened.

The original project, [webOS IPTV Player](https://github.com/lennylxx/webos-iptv-player)
by lennylxx, has none of these features unless noted: they are additions of
this port.

## What depends on how the list names things

| Feature | What it assumes | If your list differs |
| --- | --- | --- |
| **Movie versions** (the "Versions" row on a movie, `src/utils/movie-versions.ts`) | The provider lists one movie once per copy and tells copies apart by tags in the name: `Title`, `Title [L]`, `Title 4K`, `Title 4K [HDR]`, `[DV]`, `[Hybrid]`. Only those tags are read. | Copies with other tags (or none) are not grouped, so each shows as its own movie. A bracket the code does not know stays part of the title. |
| **Collapsed copies in Search** (`collapseMovieVersions`) | The same naming as above. Copies collapse into one entry, preferring the untagged copy, then `[L]`, then the other pictures. | Nothing collapses, so Search can show the same film several times. |
| **More like this** (`src/utils/related-titles.ts`) | Titles and categories in Portuguese and English: articles (`o`, `a`, `os`, `um`, `the`), tags such as `dublado` and `legendado`, `parte`/`part` numbering, and a shared title stem for franchises. | Matching by franchise gets weaker with other languages. Picks from the online recommender (TMDB, needs your own key) still work. |
| **Repaired accents** (`src/utils/lost-accents.ts`) | The provider's text lost every accented letter to `?` on its way into their database (`Ficção` arrives as `Fic??o`), and the genre names are TMDB's. | A list whose text is intact is untouched. A list that damages text differently is not repaired. The genre masks cover pt-BR, es, fr, de, pl and tr only. |
| **Hide Arabic titles** (Settings → Channels) | The list mixes Arabic-script content into the same catalog and groups, and Latin tags such as `AR |` should not count. | Only titles written in Arabic script are hidden. Content tagged only in Latin letters stays. |
| **Search by whole catalog** (Xtream) | The panel answers one unfiltered `get_vod_streams` and one `get_series`, quickly enough to preload in the background, and never needs the per-category calls. | A panel that rejects or throttles the unfiltered calls leaves Search empty until the next hourly retry. There is no per-category fallback. |
| **Program Guide switch per account** | The account's guide is large enough to threaten the TV's memory. | Harmless elsewhere: it is just a switch. |
| **Xtream catch-up endpoints** | The order in which catch-up addresses are tried (path with `.ts`, path without it, then the old `timeshift.php` form) fits the panel. | A panel that wants another form fails every attempt, and the catch-up does not play. |
| **Skip intro** (series) | Every episode of a series has an intro of about the same length, which you set once. | A series whose intros differ skips the wrong span; you can seek to correct it. |
| **Subtitle search by the bare title** | Online subtitle sites find a film by its title once tags, year and brackets are removed. | Titles that carry the year or language in the name search worse. |

## Removed on the port

The original also had a "marked copies may stutter on this TV" check, which
needed the webOS bundled service. It does not exist on Tizen, and its Movies
code and strings were removed.

## For contributors

A feature that reads provider naming belongs in this file the day it is
added: say what the name has to look like, and what the user sees when it
does not. Tests use synthetic names only.
