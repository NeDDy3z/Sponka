<div align="center">

<img src="docs/banner.png" height="96" alt="Sponka" />

### **Created from xnotes, ready for so much more.**

Your new notebook, infinite canvas, e-reader, and sketchbook - *built into a single natural, modular and expandable thinking space*. Take what you need and let the rest stay out of your way.

<p>
<a href="https://github.com/NeDDy3z/Sponka/releases/latest"><img src="https://img.shields.io/github/v/release/NeDDy3z/Sponka?style=flat-square&label=release&color=blue" alt="Release" /></a>
<a href="https://github.com/NeDDy3z/Sponka/releases"><img src="https://img.shields.io/github/downloads/NeDDy3z/Sponka/total?style=flat-square&label=downloads&color=2ea44f" alt="Downloads" /></a>
<a href="https://github.com/NeDDy3z/Sponka/commits"><img src="https://img.shields.io/github/last-commit/NeDDy3z/Sponka?style=flat-square&color=555555" alt="Last Commit" /></a>
<img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-orange?style=flat-square" alt="License: MIT" /></a>
</p>

<p>
<a href="#install">Install</a> |
<a href="ADDITIONS.md">Features (70+)</a> |
<a href="#roadmap">Roadmap</a> |
<a href="#reporting-issues">Issues</a> |
<a href="#disclaimer">Disclaimer</a> |
<a href="#special-thanks">Special thanks</a> |
<a href="#license">License</a> |
<a href="#privacy">Privacy</a>
</p>

</div>

> [!IMPORTANT]
> **Looking for App Screenshots!**
> We'd love to feature your setup! If you'd like to share a screenshot of your notes, please submit it in [Issue #181](https://github.com/NeDDy3z/Sponka/issues/181). With your permission, we will showcase it in this repository and on our app store listings - with full credit to you.


## Why **Sponka**?

**Sponka** started as a personal fork of [xnotes](https://github.com/shardulvs/xnotes-android) to add day-to-day essentials like Cloud sync and tabs, and has since grown into its own project.

* **70+ features** of its own - see the [**full list**](ADDITIONS.md)

* **In sync & backwards-compatible** with upstream xnotes

* **Free & open-source** - committed to [long-term support](https://github.com/NeDDy3z/Sponka/discussions/128) with no accounts, ads, or lock-in... EVER

* **Coming to other platforms** - Q1 2027

## Roadmap

<p>
<a href="https://github.com/users/NeDDy3z/projects/6"><img src="https://img.shields.io/badge/roadmap-board-0969da?style=flat-square" alt="Roadmap Board" /></a>
<a href="https://github.com/NeDDy3z/Sponka/issues?q=is%3Aopen+label%3Aroadmap"><img src="https://img.shields.io/github/issues/NeDDy3z/Sponka/roadmap?style=flat-square&label=planned%20items&color=8957e5" alt="Planned Items" /></a>
<a href="https://github.com/NeDDy3z/Sponka/milestones"><img src="https://img.shields.io/github/milestones/progress-percent/NeDDy3z/Sponka/1?style=flat-square&label=next%20milestone&color=2ea44f" alt="Next Milestone" /></a>
</p>

Everything planned and done is on the [roadmap board](https://github.com/users/NeDDy3z/projects/6), sorted by size and priority.

Some of the major features planned for the near future:
- **Drawing & Painting**
- **Real-time Collaboration**
- **Additional Cloud Sync Providers**
- **Other platforms**

> Beyond these milestones, I do my best to implement community requests, though I have to prioritize some over others. As a general rule: if I assign myself to an issue, it means it is either actively in development or next in line :))
> - @NeDDy3z (project dev)

## Install

<table>
<tr>
<td align="center">
<a href="https://play.google.com/store/apps/details?id=com.neddy.nnotes"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" height="80" alt="Google Play" /></a>
</td>
<td align="center">
<a href="https://f-droid.org/packages/com.neddy.nnotes"><img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" height="80" alt="F-Droid" /></a>
</td>
<td align="center">
<a href="https://github.com/NeDDy3z/Sponka/releases/latest"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" height="80" alt="GitHub" /></a>
</td>
</tr>
</table>

The GitHub version updates itself from inside the app. If you prefer, you can also get it through [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/NeDDy3z/Sponka).

> [!NOTE]
> The Google Play version is currently in closed testing. Public release is scheduled for **December 15, 2026**. To join, email your Google account email to [info@neddy.dev](mailto:info@neddy.dev) and then join [here](https://play.google.com/apps/testing/com.neddy.nnotes).

> [!NOTE]
> There is no F-Droid release yet, the app is still in F-Droid's review process.
>
> The F-Droid version is missing handwriting and math recognition (OCR), because F-Droid's policies don't allow non-free libraries like ML Kit. We're working on a free replacement.


### Versioning

Releases follow `{xnotes version}-{Sponka version}` (for example, `0.9.10-1.12.1`): the upstream xnotes base version followed by Sponka's build revision.

### Build it yourself

Requires **JDK 17** (the project pins Java 17):

```
git clone https://github.com/NeDDy3z/Sponka.git
cd Sponka
JAVA_HOME=/path/to/jdk-17 ./gradlew assembleGithubDebug
```

There are three build flavors, one per channel:

| Flavor | Release task | Differences |
| ----- | ----- | ----- |
| `github` | `assembleGithubRelease` | Built-in updater. ONNX Runtime is downloaded with the math add-on |
| `play` | `bundlePlayRelease` | No updater. ONNX Runtime is bundled, since Play does not allow downloading native code |
| `fdroid` | `assembleFdroidRelease` | No updater, no handwriting or math recognition (ML Kit is not free software) |

## Reporting issues

Please open a separate [issue](https://github.com/NeDDy3z/Sponka/issues/new/choose) for each bug or idea instead of bundling them together - it helps us track and resolve everything more efficiently.

## Disclaimer

We know many of you want to know whether AI is used in the apps you rely on, and we think that's fair, so we want to be open about it from the start. 

The Sponka team uses LLMs as a tool - mainly for research, code review and translations. Every AI-assisted change is manually reviewed and tested before release, because AI should help with human work under supervision, never replace it.

English and Czech are the only fully supported translations, checked and corrected by native speakers. All other languages are LLM-generated without a review process involving native speakers. However, they have been used by regular users for some time now without any reports of wrong translations, but if you spot a problem or want to help, please report it [here](https://github.com/NeDDy3z/Sponka/issues/new?title=Incorrect+Translation&labels=translation&assignees=NeDDy3z&body=Language%3A%0ALocation%3A%0AIncorrect%3A%0AFix%3A).

## Special thanks

- [@shardulvs](https://github.com/shardulvs) for creating xnotes
- [@failure-404](https://github.com/failure-404) for creating the app icon and for a lot of help with managing the repository and coming up with ideas.

## License

Released under the MIT License. See [LICENSE](LICENSE).

Sponka (formerly n-notes) uses the [xnotes](https://github.com/shardulvs/xnotes-android) app as its base, and has grown and changed a lot since then.

## Privacy

Sponka collects no data. See the [privacy policy](https://sponka.neddy.dev/privacy-policy) and [terms of service](https://sponka.neddy.dev/tos).
