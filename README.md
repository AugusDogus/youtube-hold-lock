<h1 align="center">YouTube Hold Lock</h1>

<p align="center">Hold for 2x. Drag down to keep it.</p>

<p align="center">
  <a href="https://github.com/AugusDogus/youtube-hold-lock/releases/latest">Download</a> ·
  <a href="docs/development.md">Development</a>
</p>

<p align="center">
  <a href="https://augusdogus.github.io/youtube-hold-lock/media/demo.mp4">
    <img src="docs/media/demo.avif" width="560" alt="Demo on Big Buck Bunny: a finger holds the video and a round 2x badge appears at the top with the hint Swipe down to lock. A short drag down fills a white ring around the badge. On release the badge shows a lock icon next to 2x, then fades while the video keeps playing at 2x. Holding again shows the badge, and letting go before the ring fills returns the video to normal speed.">
  </a>
</p>

<p align="center"><sub>Recorded on an Android emulator with <a href="https://peach.blender.org/">Big Buck Bunny</a> (CC BY 3.0, Blender Foundation). <a href="https://augusdogus.github.io/youtube-hold-lock/media/demo.mp4">Play the 1080p60 MP4</a></sub></p>

A [Morphe](https://github.com/MorpheApp/morphe-manager) patch that brings X's press-and-hold speed gesture to YouTube videos and Shorts:

- **Hold** the video to play at 2x (or your Morphe tap-and-hold speed). A round **2x** badge appears at the top.
- **Drag down** while holding. A ring fills around the badge, closing at 100dp, with a tick when it closes.
- **Let go with a full ring** to keep the speed. The badge briefly shows a lock, then fades. The lock carries over to the next videos or Shorts.
- **Hold again and let go before the ring fills** to unlock and go back to the earlier speed. Picking a speed in the speed menu also ends the lock.

Sizes, colors, springs, haptics and the 100dp lock distance follow X 12.41.0. Text uses the system font, and the lock icon is Material's.

## Install

1. Download the `.mpp` from the [latest release](https://github.com/AugusDogus/youtube-hold-lock/releases/latest).
2. In Morphe, open **Sources → Add → Local** and select the `.mpp`.
3. Select YouTube, enable **Hold lock**, and **disable Morphe's Hold gesture** patch, which handles the same long press. Patch and install.

Tested with **YouTube 21.47.483** on **Morphe Patches 2.5.0-dev.8** (Pixel 8 Pro, Android 17) and **2.6.0-dev.7** (Android 16 emulator). It depends on Morphe's playback speed patches, which are on by default.

Independent from the Morphe project. [GPL-3.0-or-later](LICENSE), with the Morphe [NOTICE](NOTICE) for the adapted parts.
