# macscreen

resizing, eyezoom, and useful f3 overlays for minecraft speedrunning. built for macos, windows, and linux.

## get it

[published releases](https://github.com/riye%2dprog/macless/releases). choose the jar matching minecraft 1.16.1 or 26.3, put it in your mods folder, and restart. fabric api is not required.

minecraft 26.3 needs java 25. minecraft 1.16.1 needs java 17 or newer.

each jar includes native libraries for apple silicon, intel macs, windows x64, and linux x64 and arm64. macos targets version 14, although compatibility with macos 14 still needs runtime verification. linux requires glibc 2.28 or newer. additional capture dependencies and exact build settings are listed in [build details](approval/build.json).

26.3 supports opengl, vulkan, and metal through a compatible external mcopt backend. 1.16.1 supports opengl and compatible meshnet direct metal or vulkan builds.

## use it

ctrl+i or f8 opens the interface. f6 toggles thin, f7 wide, f9 eyezoom, f5 preemptive, and f10 fullscreen. shortcuts can be changed, combined into chords, or set to hold. resize shortcuts also work in menus, except while typing in chat, text fields, books, or signs. camera scaling applies during play. if the pointer jumps when you open macscreen, turn on “keep cursor position in macscreen” under controls.

open rebinding, enable gameplay rebinds, and click add binding. press and release the physical key, then the game key. click either key in a row to edit it. hold modifier can require shift, ctrl, alt, or the system key for all bindings. either side works. minimum repeat delay spaces out held key repeats by up to 2000 ms. 0 uses your keyboard’s timing. chat, searches, and menus keep their normal keyboard input.

resizing changes the actual game render target inside the existing window. the operating system window keeps its size. eyezoom magnifies that image beside the game viewport, with measuring labels from 1 to 9.

normal mouse scaling applies to both axes. boat eye uses godsens (0.02291165) in the vanilla camera input, preserves your normal turn rate with whole mouse counts, and slows eyezoom independently. set ninjabrain’s 1.13+ sensitivity to 0.02291165 and its tall resolution to match eyezoom. your saved minecraft sensitivity stays unchanged. values go up to 20x, while effective turn gain stays within vanilla sensitivity limits.

the profiler redraws the section selected through vanilla number keys. mapless uses the same spike pie in every enabled resizing mode. the orange number is the block entity share of the selected section. the green number is the unspecified share. a number appears only when its row is present. the entity counter uses the displayed f3 counter.

overlay size, position, font, colors, opacity, padding, and visible content are editable under layout. click a numeric field to type a value, then press enter or leave the field to apply it. settings save automatically in `config/macscreen/`. on the first launch, macscreen copies your existing settings and window layout from `config/macless/` if available.

open ninjabrain bot and turn on “mirror in game” in macscreen’s ninjabrain tab. “position and crop” opens the mirror in layout. on macos, allow screen recording for the game and keep the bot window unminimized. on wayland, choose the bot window in the system picker.

## status

this release is not approved for submitted runs.

[binary hashes](approval/artifacts.json) and [test results](approval/evidence/release%2d1.0.2.json) cover the published 1.0.2 release.

## build

use java 25, python 3, cmake 3.24 or newer, and a c++20 compiler. freetype is built from pinned source on every platform. the gradle wrapper verifies its distribution checksum.

```sh
./gradlew assemble :legacy:assemble check
```

the platform workflow builds five native targets and assembles both universal jars. [hosted checks](https://github.com/riye%2dprog/macless/actions) build each update. detailed release and qa commands, dependency versions, and local verification setup are in [build details](approval/build.json). qa controllers and fixtures are excluded from release jars.

## license

mit.
