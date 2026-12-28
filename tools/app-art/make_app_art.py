#!/usr/bin/env python3
"""
Generates Slidekick's original launcher icon, monochrome icon, Android TV banner vector
drawables, and Google Play Store raster graphics — with zero external fetches and zero
third-party brand artwork.

    python3 tools/app-art/make_app_art.py

Writes Android vector drawables under app/src/main/res/drawable/:
- ic_launcher_foreground.xml: original stacked photo-slide & gallery landscape emblem, 60dp wide,
  centered in the 108dp adaptive icon safe zone.
- ic_launcher_monochrome.xml: single-color silhouette for Android 13+ themed icons.
- banner.xml: 320x180dp Android TV banner pairing the Slidekick emblem with the "Slidekick"
  wordmark (outlines derived from SIL OFL-licensed Liberation Sans Bold) on a twilight slate
  gradient background.

Writes Google Play Store raster PNGs under fastlane/metadata/android/en-US/images/:
- icon.png: 512x512 32-bit RGBA PNG (full-bleed; Google Play applies its own rounded mask).
- featureGraphic.png: 1024x500 24-bit RGB PNG (no alpha channel).
- tvBanner.png: 1280x720 24-bit RGB PNG (no alpha channel).

Pass --vectors-only to regenerate only the Android XML drawables without raster tools.
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DRAWABLES = ROOT / "app/src/main/res/drawable"
STORE_IMAGES = ROOT / "fastlane/metadata/android/en-US/images"
ANDROID = 'xmlns:android="http://schemas.android.com/apk/res/android"'
AAPT = 'xmlns:aapt="http://schemas.android.com/aapt"'
TOOLS = 'xmlns:tools="http://schemas.android.com/tools"'

WORDMARK_SLIDE_COLOR = "#F3F6FF"
WORDMARK_KICK_COLOR = "#8AB4FF"

# Original geometric stacked photo-slides emblem in a 64x64 local coordinate box
# (visual bounds x 6.3..57.0, y 11.2..53.0; visual center at (31.7, 32.1)).
EMBLEM_COLOR_PATHS = [
    # Back tilted "sidekick" photo slide peeking behind the hero slide (-10 deg)
    (
        "fill",
        "#7AA6FF",
        "M11.2,16.24 L39.76,11.2 A6,6 -10 0 1 46.71,16.07 L49.66,32.81 A6,6 -10 0 1 44.8,39.76 "
        "L16.24,44.8 A6,6 -10 0 1 9.29,39.93 L6.34,23.19 A6,6 -10 0 1 11.2,16.24 Z",
        0,
    ),
    # Front hero photo-slide sky base (x 15..57, y 22..53, r=6.5)
    (
        "fill",
        "#2D386E",
        "M21.5,22.0 H50.5 A6.5,6.5 0 0 1 57.0,28.5 V46.5 A6.5,6.5 0 0 1 50.5,53.0 "
        "H21.5 A6.5,6.5 0 0 1 15.0,46.5 V28.5 A6.5,6.5 0 0 1 21.5,22.0 Z",
        0,
    ),
    # Upper twilight horizon highlight
    (
        "fill",
        "#3D4C92",
        "M21.5,22.0 H50.5 A6.5,6.5 0 0 1 57.0,28.5 V37.5 C45.0,34.0 27.0,35.0 15.0,39.5 "
        "V28.5 A6.5,6.5 0 0 1 21.5,22.0 Z",
        0,
    ),
    # Warm golden sun
    (
        "fill",
        "#FFCA4B",
        "M46.2,27.4 A3.8,3.8 0 1 0 46.2,35.0 A3.8,3.8 0 1 0 46.2,27.4 Z",
        0,
    ),
    # Back lavender-violet mountain ridge
    (
        "fill",
        "#9B87F5",
        "M31.5,46.5 L42.8,35.0 Q45.4,32.4 48.0,35.1 L57.0,44.3 V46.5 A6.5,6.5 0 0 1 50.5,53.0 "
        "H21.5 A6.5,6.5 0 0 1 15.0,46.5 Z",
        0,
    ),
    # Front coral-pink mountain peak
    (
        "fill",
        "#F4729B",
        "M15.0,44.5 L27.2,31.4 Q30.2,28.1 33.2,31.4 L51.4,53.0 H21.5 A6.5,6.5 0 0 1 15.0,46.5 Z",
        0,
    ),
]

EMBLEM_MONO_PATHS = [
    # Peeking top-left edge of the tilted back slide, separated cleanly from the front card
    (
        "stroke",
        "#FFFFFF",
        "M10.4,37.2 L8.3,22.9 A3.8,3.8 -10 0 1 11.4,18.4 L40.6,13.2",
        4.6,
    ),
    # Front photo slide with mountain ridges & sun knocked out (evenOdd)
    (
        "fill-evenodd",
        "#FFFFFF",
        "M21.5,22.0 H50.5 A6.5,6.5 0 0 1 57.0,28.5 V46.5 A6.5,6.5 0 0 1 50.5,53.0 "
        "H21.5 A6.5,6.5 0 0 1 15.0,46.5 V28.5 A6.5,6.5 0 0 1 21.5,22.0 Z "
        "M20.0,45.8 L29.4,33.9 Q31.0,31.9 32.7,33.9 L39.8,42.3 L44.5,37.1 Q46.0,35.5 47.5,37.2 "
        "L51.8,42.3 V45.8 A2.2,2.2 0 0 1 49.6,48.0 H22.2 A2.2,2.2 0 0 1 20.0,45.8 Z "
        "M46.2,27.3 A3.3,3.3 0 1 0 46.2,33.9 A3.3,3.3 0 1 0 46.2,27.3 Z",
        0,
    ),
]

# Per-letter banner wordmark paths positioned in the 320x180 viewport (derived from SIL OFL
# Liberation Sans Bold; split per glyph so each path stays well under Android Lint's VectorPath limit).
SLIDE_GLYPHS = [
    # S
    "M133.6,95.3Q133.6,99 130.9,100.9Q128.2,102.9 122.9,102.9Q118.1,102.9 115.3,101.2Q112.6,99.4 111.8,96L116.9,95.2Q117.4,97.1 118.9,98Q120.4,98.9 123,98.9Q128.5,98.9 128.5,95.6Q128.5,94.5 127.9,93.8Q127.3,93.1 126.1,92.7Q125,92.2 121.7,91.6Q118.9,90.9 117.8,90.5Q116.7,90.1 115.8,89.6Q114.9,89 114.3,88.3Q113.7,87.5 113.4,86.5Q113,85.4 113,84.1Q113,80.7 115.6,78.9Q118.1,77.1 123,77.1Q127.6,77.1 129.9,78.6Q132.3,80 133,83.4L127.9,84.1Q127.5,82.5 126.3,81.7Q125.1,80.8 122.9,80.8Q118.1,80.8 118.1,83.8Q118.1,84.8 118.6,85.4Q119.1,86 120.1,86.5Q121.1,86.9 124.1,87.6Q127.7,88.3 129.3,89Q130.8,89.6 131.7,90.5Q132.6,91.3 133.1,92.5Q133.6,93.7 133.6,95.3Z",
    # l
    "M137.6,102.5V76.2H142.5V102.5Z",
    # i
    "M147.7,79.8V76.2H152.6V79.8ZM147.7,102.5V83.3H152.6V102.5Z",
    # d
    "M170.2,102.5Q170.1,102.2 170,101.2Q169.9,100.1 169.9,99.4H169.9Q168.2,102.9 163.7,102.9Q160.4,102.9 158.5,100.2Q156.7,97.6 156.7,92.9Q156.7,88.1 158.6,85.5Q160.6,82.9 164.1,82.9Q166.1,82.9 167.6,83.8Q169.1,84.7 169.9,86.3H169.9L169.9,83.2V76.2H174.9V98.3Q174.9,100.1 175,102.5ZM170,92.8Q170,89.7 168.9,88Q167.9,86.3 165.9,86.3Q163.9,86.3 162.9,88Q161.9,89.6 161.9,92.9Q161.9,99.4 165.8,99.4Q167.8,99.4 168.9,97.7Q170,96 170,92.8Z",
    # e
    "M187.8,102.9Q183.5,102.9 181.2,100.3Q178.8,97.7 178.8,92.8Q178.8,88.1 181.2,85.5Q183.6,82.9 187.9,82.9Q192,82.9 194.2,85.7Q196.4,88.4 196.4,93.7V93.9H184.1Q184.1,96.7 185.1,98.1Q186.1,99.5 188.1,99.5Q190.7,99.5 191.4,97.2L196.1,97.6Q194.1,102.9 187.8,102.9ZM187.8,86.1Q186.1,86.1 185.1,87.3Q184.2,88.5 184.1,90.7H191.6Q191.4,88.4 190.4,87.2Q189.5,86.1 187.8,86.1Z",
]

KICK_GLYPHS = [
    # k
    "M212.4,102.5L207.3,93.8L205.1,95.3V102.5H200.2V76.2H205.1V91.3L212,83.3H217.4L210.6,90.8L217.9,102.5Z",
    # i
    "M220.4,79.8V76.2H225.4V79.8ZM220.4,102.5V83.3H225.4V102.5Z",
    # c
    "M238.5,102.9Q234.1,102.9 231.7,100.3Q229.3,97.7 229.3,93Q229.3,88.3 231.7,85.6Q234.1,82.9 238.5,82.9Q241.9,82.9 244.1,84.7Q246.4,86.4 246.9,89.4L241.9,89.6Q241.7,88.1 240.8,87.2Q240,86.4 238.4,86.4Q234.6,86.4 234.6,92.8Q234.6,99.4 238.5,99.4Q239.9,99.4 240.9,98.6Q241.8,97.7 242.1,95.9L247.1,96.1Q246.8,98.1 245.7,99.6Q244.5,101.2 242.7,102Q240.8,102.9 238.5,102.9Z",
    # k
    "M262.9,102.5L257.8,93.8L255.7,95.3V102.5H250.7V76.2H255.7V91.3L262.5,83.3H267.9L261.1,90.8L268.4,102.5Z",
]


def render_android_path(kind, color, data, stroke_width, indent="        "):
    if kind == "fill":
        return [
            f"{indent}<path",
            f'{indent}    android:fillColor="{color}"',
            f'{indent}    android:pathData="{data}" />',
        ]
    if kind == "fill-evenodd":
        return [
            f"{indent}<path",
            f'{indent}    android:fillColor="{color}"',
            f'{indent}    android:fillType="evenOdd"',
            f'{indent}    android:pathData="{data}" />',
        ]
    return [
        f"{indent}<path",
        f'{indent}    android:pathData="{data}"',
        f'{indent}    android:strokeColor="{color}"',
        f'{indent}    android:strokeLineCap="round"',
        f'{indent}    android:strokeLineJoin="round"',
        f'{indent}    android:strokeWidth="{stroke_width}" />',
    ]


def render_svg_path(kind, color, data, stroke_width, indent="    "):
    if kind == "fill":
        return f'{indent}<path fill="{color}" d="{data}" />'
    if kind == "fill-evenodd":
        return f'{indent}<path fill="{color}" fill-rule="evenodd" d="{data}" />'
    return (
        f'{indent}<path fill="none" stroke="{color}" stroke-width="{stroke_width}" '
        f'stroke-linecap="round" stroke-linejoin="round" d="{data}" />'
    )


def icon_xml(paths):
    # Scale the 64x64 emblem to 60dp centered at (54, 54) in the 108dp adaptive icon canvas
    # (visual center of the emblem is at (31.7, 32.1), keeping every vertex inside the 66dp safe circle).
    scale = 60.0 / 64.0
    tx = 54.0 - 31.7 * scale
    ty = 54.0 - 32.1 * scale
    lines = [
        "<!-- Made by tools/app-art/make_app_art.py. -->",
        f"<vector {ANDROID}",
        '    android:width="108dp"',
        '    android:height="108dp"',
        '    android:viewportWidth="108"',
        '    android:viewportHeight="108">',
        "    <group",
        f'        android:scaleX="{scale:.5f}"',
        f'        android:scaleY="{scale:.5f}"',
        f'        android:translateX="{tx:.3f}"',
        f'        android:translateY="{ty:.3f}">',
    ]
    for kind, color, data, sw in paths:
        lines += render_android_path(kind, color, data, sw)
    lines += ["    </group>", "</vector>", ""]
    return "\n".join(lines)


def banner_xml():
    # Emblem scaled to 58dp on the left of the centered "Slidekick" wordmark.
    scale = 58.0 / 64.0
    tx = 46.180
    ty = 61.227
    lines = [
        "<!-- Made by tools/app-art/make_app_art.py. The launcher draws this banner once, so its size",
        "     doesn't cost anything, and as a vector it stays sharp on any TV. -->",
        f"<vector {ANDROID}",
        f"    {AAPT}",
        f"    {TOOLS}",
        '    tools:ignore="VectorRaster"',
        '    android:width="320dp"',
        '    android:height="180dp"',
        '    android:viewportWidth="320"',
        '    android:viewportHeight="180">',
        '    <path android:pathData="M0,0h320v180h-320z">',
        '        <aapt:attr name="android:fillColor">',
        "            <gradient",
        '                android:endX="320"',
        '                android:endY="180"',
        '                android:startX="0"',
        '                android:startY="0"',
        '                android:type="linear">',
        '                <item android:color="#FF1B2238" android:offset="0" />',
        '                <item android:color="#FF141824" android:offset="0.55" />',
        '                <item android:color="#FF171426" android:offset="1" />',
        "            </gradient>",
        "        </aapt:attr>",
        "    </path>",
        '    <path android:pathData="M0,0h320v180h-320z">',
        '        <aapt:attr name="android:fillColor">',
        "            <gradient",
        '                android:centerX="76"',
        '                android:centerY="88"',
        '                android:gradientRadius="115"',
        '                android:type="radial">',
        '                <item android:color="#2E4B6EE8" android:offset="0" />',
        '                <item android:color="#004B6EE8" android:offset="1" />',
        "            </gradient>",
        "        </aapt:attr>",
        "    </path>",
        '    <path android:pathData="M0,0h320v180h-320z">',
        '        <aapt:attr name="android:fillColor">',
        "            <gradient",
        '                android:centerX="272"',
        '                android:centerY="145"',
        '                android:gradientRadius="120"',
        '                android:type="radial">',
        '                <item android:color="#249B87F5" android:offset="0" />',
        '                <item android:color="#009B87F5" android:offset="1" />',
        "            </gradient>",
        "        </aapt:attr>",
        "    </path>",
        "    <group",
        f'        android:scaleX="{scale:.5f}"',
        f'        android:scaleY="{scale:.5f}"',
        f'        android:translateX="{tx:.3f}"',
        f'        android:translateY="{ty:.3f}">',
    ]
    for kind, color, data, sw in EMBLEM_COLOR_PATHS:
        lines += render_android_path(kind, color, data, sw)
    lines.append("    </group>")
    for d in SLIDE_GLYPHS:
        lines += render_android_path("fill", WORDMARK_SLIDE_COLOR, d, 0, indent="    ")
    for d in KICK_GLYPHS:
        lines += render_android_path("fill", WORDMARK_KICK_COLOR, d, 0, indent="    ")
    lines += ["</vector>", ""]
    return "\n".join(lines)


def play_icon_svg():
    # 512x512 full-bleed Google Play app icon (Google Play applies its own rounded mask).
    # Emblem scaled to 356px (~70% of canvas) centered at (256, 256) for crisp visibility at all sizes.
    scale = 356.0 / 64.0
    tx = 256.0 - 31.7 * scale
    ty = 256.0 - 32.1 * scale
    emblem = "\n".join(
        render_svg_path(kind, color, data, sw, indent="      ")
        for kind, color, data, sw in EMBLEM_COLOR_PATHS
    )
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="512" y2="512" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1D253E" />
      <stop offset="55%" stop-color="#141824" />
      <stop offset="100%" stop-color="#19152B" />
    </linearGradient>
    <radialGradient id="glowBlue" cx="192" cy="168" r="245" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#4B6EE8" stop-opacity="0.22" />
      <stop offset="100%" stop-color="#4B6EE8" stop-opacity="0" />
    </radialGradient>
    <radialGradient id="glowViolet" cx="370" cy="390" r="235" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#9B87F5" stop-opacity="0.16" />
      <stop offset="100%" stop-color="#9B87F5" stop-opacity="0" />
    </radialGradient>
  </defs>
  <rect width="512" height="512" fill="url(#bg)" />
  <rect width="512" height="512" fill="url(#glowBlue)" />
  <rect width="512" height="512" fill="url(#glowViolet)" />
  <g transform="translate({tx:.3f},{ty:.3f}) scale({scale:.5f})">
{emblem}
  </g>
</svg>
"""


def play_tv_banner_svg():
    # 1280x720 Android TV store banner (exact 4x vector render of the 320x180 launcher banner).
    scale = 58.0 / 64.0
    tx = 46.180
    ty = 61.227
    emblem = "\n".join(
        render_svg_path(kind, color, data, sw, indent="    ")
        for kind, color, data, sw in EMBLEM_COLOR_PATHS
    )
    slide_paths = "\n".join(
        f'  <path fill="{WORDMARK_SLIDE_COLOR}" d="{d}" />' for d in SLIDE_GLYPHS
    )
    kick_paths = "\n".join(
        f'  <path fill="{WORDMARK_KICK_COLOR}" d="{d}" />' for d in KICK_GLYPHS
    )
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720" viewBox="0 0 320 180">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="320" y2="180" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1B2238" />
      <stop offset="55%" stop-color="#141824" />
      <stop offset="100%" stop-color="#171426" />
    </linearGradient>
    <radialGradient id="glowBlue" cx="76" cy="88" r="115" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#4B6EE8" stop-opacity="0.18" />
      <stop offset="100%" stop-color="#4B6EE8" stop-opacity="0" />
    </radialGradient>
    <radialGradient id="glowViolet" cx="272" cy="145" r="120" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#9B87F5" stop-opacity="0.14" />
      <stop offset="100%" stop-color="#9B87F5" stop-opacity="0" />
    </radialGradient>
  </defs>
  <rect width="320" height="180" fill="url(#bg)" />
  <rect width="320" height="180" fill="url(#glowBlue)" />
  <rect width="320" height="180" fill="url(#glowViolet)" />
  <g transform="translate({tx:.3f},{ty:.3f}) scale({scale:.5f})">
{emblem}
  </g>
{slide_paths}
{kick_paths}
</svg>
"""


def play_feature_graphic_svg():
    # 1024x500 Google Play Feature Graphic (24-bit RGB, no alpha).
    # Keeps all core branding and copy well inside Play Store's central safe zone.
    emblem_scale = 1.62
    emblem_tx = 72.0
    emblem_ty = 107.0

    # Place the vector wordmark cleanly beside the emblem (optically aligned with the front slide).
    word_scale = 2.02
    word_tx = 188.0 - 111.8 * word_scale
    word_ty = 165.0 - 90.0 * word_scale

    emblem = "\n".join(
        render_svg_path(kind, color, data, sw, indent="    ")
        for kind, color, data, sw in EMBLEM_COLOR_PATHS
    )
    slide_paths = "\n".join(
        f'    <path fill="{WORDMARK_SLIDE_COLOR}" d="{d}" />' for d in SLIDE_GLYPHS
    )
    kick_paths = "\n".join(
        f'    <path fill="{WORDMARK_KICK_COLOR}" d="{d}" />' for d in KICK_GLYPHS
    )

    scrubber_dots = "\n".join(
        f'  <circle cx="972" cy="{y}" r="2.2" fill="#8AB4FF" fill-opacity="0.28" />'
        for y in range(132, 392, 22)
    )

    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="500" viewBox="0 0 1024 500">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1024" y2="500" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1C243D" />
      <stop offset="52%" stop-color="#141824" />
      <stop offset="100%" stop-color="#19142B" />
    </linearGradient>
    <radialGradient id="glowBlue" cx="215" cy="215" r="360" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#4B6EE8" stop-opacity="0.22" />
      <stop offset="100%" stop-color="#4B6EE8" stop-opacity="0" />
    </radialGradient>
    <radialGradient id="glowViolet" cx="775" cy="295" r="340" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#9B87F5" stop-opacity="0.18" />
      <stop offset="100%" stop-color="#9B87F5" stop-opacity="0" />
    </radialGradient>
    <radialGradient id="glowCoral" cx="840" cy="125" r="230" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#F4729B" stop-opacity="0.11" />
      <stop offset="100%" stop-color="#F4729B" stop-opacity="0" />
    </radialGradient>
    <linearGradient id="accentBar" x1="80" y1="0" x2="210" y2="0" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#7AA6FF" />
      <stop offset="55%" stop-color="#9B87F5" />
      <stop offset="100%" stop-color="#F4729B" />
    </linearGradient>
    <linearGradient id="card1Sky" x1="636" y1="84" x2="932" y2="246" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#2A3B7A" />
      <stop offset="55%" stop-color="#4A4B9C" />
      <stop offset="100%" stop-color="#8B5E9C" />
    </linearGradient>
    <linearGradient id="card1Water" x1="636" y1="205" x2="636" y2="250" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#222C58" />
      <stop offset="100%" stop-color="#171D3B" />
    </linearGradient>
    <linearGradient id="card2Sky" x1="636" y1="264" x2="776" y2="404" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1E2C5E" />
      <stop offset="100%" stop-color="#353E82" />
    </linearGradient>
    <linearGradient id="card3Sky" x1="792" y1="264" x2="932" y2="404" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#483B80" />
      <stop offset="55%" stop-color="#9A5A8E" />
      <stop offset="100%" stop-color="#E7827B" />
    </linearGradient>
    <clipPath id="clipCard1">
      <rect x="636" y="84" width="296" height="164" rx="16" />
    </clipPath>
    <clipPath id="clipCard2">
      <rect x="636" y="264" width="140" height="140" rx="14" />
    </clipPath>
    <clipPath id="clipCard3">
      <rect x="792" y="264" width="140" height="140" rx="14" />
    </clipPath>
  </defs>

  <rect width="1024" height="500" fill="url(#bg)" />
  <rect width="1024" height="500" fill="url(#glowBlue)" />
  <rect width="1024" height="500" fill="url(#glowViolet)" />
  <rect width="1024" height="500" fill="url(#glowCoral)" />

  <!-- Left brand lockup -->
  <g transform="translate({emblem_tx:.3f},{emblem_ty:.3f}) scale({emblem_scale:.5f})">
{emblem}
  </g>
  <g transform="translate({word_tx:.3f},{word_ty:.3f}) scale({word_scale:.5f})">
{slide_paths}
{kick_paths}
  </g>

  <rect x="82" y="226" width="128" height="4" rx="2" fill="url(#accentBar)" />

  <text x="82" y="274" fill="#EEF2FF" font-family="Liberation Sans, DejaVu Sans, sans-serif" font-size="25" font-weight="700">
    Your Immich photo &amp; video library
  </text>
  <text x="82" y="307" fill="#B8C7EE" font-family="Liberation Sans, DejaVu Sans, sans-serif" font-size="22" font-weight="400">
    Self-hosted &amp; built for Android TV
  </text>

  <!-- Feature pills (inside safe zone) -->
  <g font-family="Liberation Sans, DejaVu Sans, sans-serif" font-size="14.5" font-weight="600">
    <rect x="82" y="344" width="142" height="36" rx="18" fill="#1F2740" stroke="#7AA6FF" stroke-opacity="0.38" stroke-width="1.2" />
    <text x="153" y="367" text-anchor="middle" fill="#D5E2FF">D-Pad Remote</text>

    <rect x="236" y="344" width="154" height="36" rx="18" fill="#1F2740" stroke="#9B87F5" stroke-opacity="0.42" stroke-width="1.2" />
    <text x="313" y="367" text-anchor="middle" fill="#D5E2FF">4K &amp; Slideshows</text>

    <rect x="402" y="344" width="148" height="36" rx="18" fill="#1F2740" stroke="#F4729B" stroke-opacity="0.38" stroke-width="1.2" />
    <text x="476" y="367" text-anchor="middle" fill="#D5E2FF">TV Screensaver</text>
  </g>

  <!-- Right stylized TV gallery mosaic -->
  <!-- Featured landscape card with Android TV focus ring -->
  <g clip-path="url(#clipCard1)">
    <rect x="636" y="84" width="296" height="164" fill="url(#card1Sky)" />
    <circle cx="852" cy="134" r="24" fill="#FFCA4B" fill-opacity="0.95" />
    <circle cx="852" cy="134" r="42" fill="#FFCA4B" fill-opacity="0.18" />
    <path fill="#7E71D8" d="M636,214 L735,148 Q752,137 769,149 L856,210 L932,168 L932,248 L636,248 Z" />
    <path fill="#D96792" d="M636,222 L696,174 Q712,161 728,174 L816,248 L636,248 Z" />
    <rect x="636" y="206" width="296" height="42" fill="url(#card1Water)" fill-opacity="0.82" />
    <rect x="820" y="216" width="64" height="3.5" rx="1.75" fill="#FFCA4B" fill-opacity="0.55" />
    <rect x="832" y="226" width="40" height="3" rx="1.5" fill="#FFCA4B" fill-opacity="0.35" />
    <rect x="652" y="213" width="84" height="22" rx="11" fill="#141824" fill-opacity="0.72" />
    <text x="694" y="228" text-anchor="middle" fill="#F3F6FF" font-family="Liberation Sans, DejaVu Sans, sans-serif" font-size="11.5" font-weight="600">Memories</text>
  </g>
  <rect x="636" y="84" width="296" height="164" rx="16" fill="none" stroke="#DCE6FF" stroke-width="3" />

  <!-- Bottom-left starry night tile -->
  <g clip-path="url(#clipCard2)">
    <rect x="636" y="264" width="140" height="140" fill="url(#card2Sky)" />
    <path fill="#E8EEFF" fill-opacity="0.94" d="M736,283 A13,13 0 1 0 747,303 A10.5,10.5 0 1 1 736,283 Z" />
    <circle cx="662" cy="288" r="1.8" fill="#F3F6FF" fill-opacity="0.85" />
    <circle cx="688" cy="279" r="1.4" fill="#F3F6FF" fill-opacity="0.65" />
    <circle cx="705" cy="306" r="1.5" fill="#F3F6FF" fill-opacity="0.7" />
    <circle cx="668" cy="316" r="1.2" fill="#8AB4FF" fill-opacity="0.8" />
    <circle cx="754" cy="322" r="1.4" fill="#F3F6FF" fill-opacity="0.6" />
    <path fill="#4C58A6" d="M636,368 Q674,334 718,354 Q748,368 776,348 L776,404 L636,404 Z" />
    <path fill="#252E60" d="M636,384 Q686,356 734,376 L776,392 L776,404 L636,404 Z" />
  </g>
  <rect x="636" y="264" width="140" height="140" rx="14" fill="none" stroke="#8AB4FF" stroke-opacity="0.22" stroke-width="1.2" />

  <!-- Bottom-right coastal sunset video tile -->
  <g clip-path="url(#clipCard3)">
    <rect x="792" y="264" width="140" height="140" fill="url(#card3Sky)" />
    <circle cx="862" cy="336" r="24" fill="#FFD36B" fill-opacity="0.92" />
    <rect x="792" y="346" width="140" height="58" fill="#2A2B5E" />
    <path fill="#F4729B" fill-opacity="0.45" d="M792,346 H932 V358 Q862,366 792,356 Z" />
    <rect x="838" y="362" width="48" height="3.5" rx="1.75" fill="#FFD36B" fill-opacity="0.65" />
    <rect x="847" y="372" width="30" height="3" rx="1.5" fill="#FFD36B" fill-opacity="0.4" />
    <rect x="876" y="274" width="46" height="20" rx="10" fill="#141824" fill-opacity="0.68" />
    <polygon points="887,280 887,288 894,284" fill="#F3F6FF" />
    <text x="907" y="288" text-anchor="middle" fill="#F3F6FF" font-family="Liberation Sans, DejaVu Sans, sans-serif" font-size="10.5" font-weight="600">0:24</text>
  </g>
  <rect x="792" y="264" width="140" height="140" rx="14" fill="none" stroke="#8AB4FF" stroke-opacity="0.22" stroke-width="1.2" />

  <!-- Subtle timeline scrubber rail motif -->
  <line x1="972" y1="120" x2="972" y2="394" stroke="#8AB4FF" stroke-opacity="0.16" stroke-width="2" stroke-linecap="round" />
{scrubber_dots}
  <rect x="963" y="150" width="18" height="5" rx="2.5" fill="#9B87F5" />
</svg>
"""


def rasterize_svg(svg_content: str, dest: Path, width: int, height: int, keep_alpha: bool) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix=".svg", mode="w", encoding="utf-8") as tmp:
        tmp.write(svg_content)
        tmp.flush()
        svg_path = Path(tmp.name)

        rsvg = shutil.which("rsvg-convert")
        inkscape = shutil.which("inkscape")
        magick = shutil.which("magick")

        if rsvg:
            subprocess.run(
                [rsvg, "-w", str(width), "-h", str(height), "-o", str(dest), str(svg_path)],
                check=True,
            )
        elif inkscape:
            subprocess.run(
                [
                    inkscape,
                    str(svg_path),
                    "--export-type=png",
                    f"--export-width={width}",
                    f"--export-height={height}",
                    f"--export-filename={dest}",
                ],
                check=True,
            )
        elif magick:
            subprocess.run(
                [
                    magick,
                    "-background",
                    "none",
                    str(svg_path),
                    "-resize",
                    f"{width}x{height}!",
                    str(dest),
                ],
                check=True,
            )
        else:
            try:
                import cairosvg  # type: ignore[import-not-found]
            except ImportError as exc:
                raise RuntimeError(
                    "Need rsvg-convert (librsvg2-bin), inkscape, magick, or cairosvg to render Play Store PNGs."
                ) from exc
            cairosvg.svg2png(
                bytestring=svg_content.encode("utf-8"),
                write_to=str(dest),
                output_width=width,
                output_height=height,
            )

    # Normalize exact PNG bit depth / alpha channel for Google Play Console compliance.
    try:
        from PIL import Image
    except ImportError:
        return

    with Image.open(dest) as img:
        target_mode = "RGBA" if keep_alpha else "RGB"
        if img.mode != target_mode:
            if keep_alpha:
                img = img.convert("RGBA")
            else:
                bg = Image.new("RGB", img.size, (20, 24, 36))
                if img.mode in ("RGBA", "LA"):
                    bg.paste(img, mask=img.split()[-1])
                else:
                    bg.paste(img)
                img = bg
        if img.size != (width, height):
            img = img.resize((width, height), Image.Resampling.LANCZOS)
        img.save(dest, format="PNG", optimize=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Slidekick app and Play Store artwork.")
    parser.add_argument(
        "--vectors-only",
        action="store_true",
        help="Only write Android XML vector drawables (skip Play Store PNG generation).",
    )
    args = parser.parse_args()

    (DRAWABLES / "banner.xml").write_text(banner_xml(), encoding="utf-8")
    (DRAWABLES / "ic_launcher_foreground.xml").write_text(
        icon_xml(EMBLEM_COLOR_PATHS), encoding="utf-8"
    )
    (DRAWABLES / "ic_launcher_monochrome.xml").write_text(
        icon_xml(EMBLEM_MONO_PATHS), encoding="utf-8"
    )
    print(f"Wrote banner.xml, ic_launcher_foreground.xml, and ic_launcher_monochrome.xml in {DRAWABLES}")

    if not args.vectors_only:
        rasterize_svg(play_icon_svg(), STORE_IMAGES / "icon.png", 512, 512, keep_alpha=True)
        rasterize_svg(
            play_feature_graphic_svg(),
            STORE_IMAGES / "featureGraphic.png",
            1024,
            500,
            keep_alpha=False,
        )
        rasterize_svg(
            play_tv_banner_svg(),
            STORE_IMAGES / "tvBanner.png",
            1280,
            720,
            keep_alpha=False,
        )
        print(f"Wrote icon.png (512x512), featureGraphic.png (1024x500), and tvBanner.png (1280x720) in {STORE_IMAGES}")


if __name__ == "__main__":
    main()
