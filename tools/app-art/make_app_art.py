#!/usr/bin/env python3
"""
Generates ImmichHome's original launcher icon, monochrome icon, Android TV banner vector
drawables, and Google Play Store raster graphics — with zero external fetches and zero
third-party brand artwork.

    python3 tools/app-art/make_app_art.py

Writes Android vector drawables under app/src/main/res/drawable/:
- ic_launcher_foreground.xml: original geometric house-roof & gallery landscape emblem, 60dp wide,
  centered in the 108dp adaptive icon safe zone.
- ic_launcher_monochrome.xml: single-color silhouette for Android 13+ themed icons.
- banner.xml: 320x180dp Android TV banner pairing the ImmichHome emblem with the "ImmichHome"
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

WORDMARK_IMMICH_COLOR = "#F3F6FF"
WORDMARK_HOME_COLOR = "#8AB4FF"

# Original geometric house-roof + photo-gallery emblem in a 64x64 local coordinate box
# (visual center at (32, 33)).
EMBLEM_COLOR_PATHS = [
    # Rounded photo-frame sky base (x 11.5..52.5, y 26.5..57.5, r=7)
    (
        "fill",
        "#2D386E",
        "M18.5,26.5 H45.5 A7,7 0 0 1 52.5,33.5 V50.5 A7,7 0 0 1 45.5,57.5 H18.5 A7,7 0 0 1 11.5,50.5 V33.5 A7,7 0 0 1 18.5,26.5 Z",
        0,
    ),
    # Upper twilight horizon highlight
    (
        "fill",
        "#3D4C92",
        "M18.5,26.5 H45.5 A7,7 0 0 1 52.5,33.5 V42.0 C41,38.5 23,39.5 11.5,44.0 V33.5 A7,7 0 0 1 18.5,26.5 Z",
        0,
    ),
    # Warm golden sun
    (
        "fill",
        "#FFCA4B",
        "M42.0,31.8 A3.8,3.8 0 1 0 42.0,39.4 A3.8,3.8 0 1 0 42.0,31.8 Z",
        0,
    ),
    # Back lavender-violet mountain ridge
    (
        "fill",
        "#9B87F5",
        "M27.5,51.0 L38.6,39.4 Q41.2,36.8 43.8,39.5 L52.5,48.6 V50.5 A7,7 0 0 1 45.5,57.5 H18.5 A7,7 0 0 1 11.5,50.5 Z",
        0,
    ),
    # Front coral-pink mountain peak
    (
        "fill",
        "#F4729B",
        "M11.5,49.0 L23.4,35.8 Q26.4,32.5 29.4,35.8 L47.2,57.5 H18.5 A7,7 0 0 1 11.5,50.5 Z",
        0,
    ),
    # Pitched house roof crowning the gallery frame
    (
        "stroke",
        "#7AA6FF",
        "M6.5,27.0 L30.2,9.3 Q32,8.0 33.8,9.3 L57.5,27.0",
        6.0,
    ),
]

EMBLEM_MONO_PATHS = [
    (
        "stroke",
        "#FFFFFF",
        "M6.5,27.0 L30.2,9.3 Q32,8.0 33.8,9.3 L57.5,27.0",
        6.0,
    ),
    (
        "fill-evenodd",
        "#FFFFFF",
        "M18.5,26.5 H45.5 A7,7 0 0 1 52.5,33.5 V50.5 A7,7 0 0 1 45.5,57.5 H18.5 A7,7 0 0 1 11.5,50.5 V33.5 A7,7 0 0 1 18.5,26.5 Z "
        "M16.5,50.2 L25.6,38.4 Q27.2,36.4 28.9,38.4 L35.8,46.8 L40.4,41.6 Q41.9,40.0 43.4,41.7 L47.5,46.8 V50.2 A2.3,2.3 0 0 1 45.2,52.5 H18.8 A2.3,2.3 0 0 1 16.5,50.2 Z "
        "M42.2,31.6 A3.3,3.3 0 1 0 42.2,38.2 A3.3,3.3 0 1 0 42.2,31.6 Z",
        0,
    ),
]

# Per-letter banner wordmark paths positioned in the 320x180 viewport (derived from SIL OFL
# Liberation Sans Bold; split per glyph so each path stays well under Android Lint's VectorPath limit).
IMMICH_GLYPHS = [
    # I
    "M93.81,102.84L93.81,81.17L98.34,81.17L98.34,102.84Z",
    # m
    "M112,102.84L112,93.5Q112,89.12 109.47,89.12Q108.17,89.12 107.34,90.46Q106.52,91.8 106.52,93.92L106.52,102.84L102.2,102.84L102.2,89.92Q102.2,88.58 102.16,87.73Q102.12,86.87 102.08,86.2L106.2,86.2Q106.24,86.49 106.32,87.76Q106.4,89.03 106.4,89.5L106.46,89.5Q107.26,87.6 108.45,86.74Q109.64,85.87 111.3,85.87Q115.12,85.87 115.93,89.5L116.03,89.5Q116.87,87.57 118.06,86.72Q119.24,85.87 121.07,85.87Q123.5,85.87 124.78,87.53Q126.05,89.18 126.05,92.27L126.05,102.84L121.76,102.84L121.76,93.5Q121.76,89.12 119.24,89.12Q117.98,89.12 117.17,90.34Q116.36,91.57 116.29,93.72L116.29,102.84Z",
    # m
    "M139.56,102.84L139.56,93.5Q139.56,89.12 137.03,89.12Q135.73,89.12 134.9,90.46Q134.08,91.8 134.08,93.92L134.08,102.84L129.76,102.84L129.76,89.92Q129.76,88.58 129.72,87.73Q129.68,86.87 129.63,86.2L133.76,86.2Q133.8,86.49 133.88,87.76Q133.96,89.03 133.96,89.5L134.02,89.5Q134.82,87.6 136.01,86.74Q137.2,85.87 138.86,85.87Q142.68,85.87 143.49,89.5L143.59,89.5Q144.43,87.57 145.62,86.72Q146.8,85.87 148.63,85.87Q151.06,85.87 152.34,87.53Q153.61,89.18 153.61,92.27L153.61,102.84L149.32,102.84L149.32,93.5Q149.32,89.12 146.8,89.12Q145.54,89.12 144.73,90.34Q143.92,91.57 143.85,93.72L143.85,102.84Z",
    # i
    "M157.32,83.2L157.32,80.01L161.64,80.01L161.64,83.2ZM157.32,102.84L157.32,86.2L161.64,86.2L161.64,102.84Z",
    # c
    "M172.55,103.15Q168.77,103.15 166.71,100.89Q164.65,98.64 164.65,94.61Q164.65,90.49 166.73,88.19Q168.8,85.89 172.62,85.89Q175.55,85.89 177.48,87.37Q179.4,88.84 179.89,91.44L175.54,91.66Q175.35,90.38 174.62,89.62Q173.88,88.86 172.52,88.86Q169.19,88.86 169.19,94.44Q169.19,100.19 172.59,100.19Q173.82,100.19 174.65,99.42Q175.48,98.64 175.68,97.1L180.01,97.3Q179.78,99.01 178.79,100.35Q177.8,101.69 176.18,102.42Q174.57,103.15 172.55,103.15Z",
    # h
    "M186.95,89.52Q187.82,87.61 189.15,86.75Q190.47,85.89 192.3,85.89Q194.95,85.89 196.36,87.52Q197.78,89.15 197.78,92.29L197.78,102.84L193.47,102.84L193.47,93.52Q193.47,89.14 190.5,89.14Q188.93,89.14 187.97,90.48Q187.01,91.83 187.01,93.93L187.01,102.84L182.69,102.84L182.69,80.01L187.01,80.01L187.01,86.24Q187.01,87.92 186.89,89.52Z",
]

HOME_GLYPHS = [
    # H
    "M216.32,102.84L216.32,93.55L206.87,93.55L206.87,102.84L202.34,102.84L202.34,81.17L206.87,81.17L206.87,89.8L216.32,89.8L216.32,81.17L220.85,81.17L220.85,102.84Z",
    # o
    "M240.54,94.5Q240.54,98.55 238.29,100.85Q236.05,103.15 232.08,103.15Q228.19,103.15 225.97,100.84Q223.76,98.53 223.76,94.5Q223.76,90.49 225.97,88.19Q228.19,85.89 232.17,85.89Q236.25,85.89 238.39,88.11Q240.54,90.34 240.54,94.5ZM236.02,94.5Q236.02,91.54 235.05,90.2Q234.08,88.86 232.23,88.86Q228.29,88.86 228.29,94.5Q228.29,97.29 229.26,98.74Q230.22,100.19 232.03,100.19Q236.02,100.19 236.02,94.5Z",
    # m
    "M253.32,102.84L253.32,93.5Q253.32,89.12 250.79,89.12Q249.49,89.12 248.66,90.46Q247.84,91.8 247.84,93.92L247.84,102.84L243.52,102.84L243.52,89.92Q243.52,88.58 243.48,87.73Q243.44,86.87 243.39,86.2L247.52,86.2Q247.56,86.49 247.64,87.76Q247.72,89.03 247.72,89.5L247.78,89.5Q248.58,87.6 249.77,86.74Q250.96,85.87 252.62,85.87Q256.44,85.87 257.25,89.5L257.35,89.5Q258.19,87.57 259.38,86.72Q260.56,85.87 262.39,85.87Q264.82,85.87 266.1,87.53Q267.37,89.18 267.37,92.27L267.37,102.84L263.08,102.84L263.08,93.5Q263.08,89.12 260.56,89.12Q259.3,89.12 258.49,90.34Q257.68,91.57 257.61,93.72L257.61,102.84Z",
    # e
    "M277.89,103.15Q274.14,103.15 272.12,100.93Q270.11,98.7 270.11,94.44Q270.11,90.32 272.15,88.11Q274.2,85.89 277.95,85.89Q281.54,85.89 283.43,88.27Q285.32,90.64 285.32,95.23L285.32,95.35L274.64,95.35Q274.64,97.78 275.54,99.02Q276.44,100.26 278.11,100.26Q280.4,100.26 281,98.27L285.07,98.63Q283.3,103.15 277.89,103.15ZM277.89,88.61Q276.37,88.61 275.54,89.67Q274.72,90.74 274.68,92.64L281.14,92.64Q281.01,90.63 280.17,89.62Q279.32,88.61 277.89,88.61Z",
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
    # (visual center of the emblem is at (32, 33), keeping every vertex well inside the 66dp safe circle).
    scale = 60.0 / 64.0
    tx = 54.0 - 32.0 * scale
    ty = 54.0 - 33.0 * scale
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
    # Emblem scaled to 54dp on the left of the centered "ImmichHome" wordmark.
    scale = 54.0 / 64.0
    tx = 30.651
    ty = 60.312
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
        '                android:centerX="72"',
        '                android:centerY="86"',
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
        '                android:centerX="275"',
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
    for d in IMMICH_GLYPHS:
        lines += render_android_path("fill", WORDMARK_IMMICH_COLOR, d, 0, indent="    ")
    for d in HOME_GLYPHS:
        lines += render_android_path("fill", WORDMARK_HOME_COLOR, d, 0, indent="    ")
    lines += ["</vector>", ""]
    return "\n".join(lines)


def play_icon_svg():
    # 512x512 full-bleed Google Play app icon (Google Play applies its own rounded mask).
    # Emblem scaled to 352px (68.75% of canvas) centered at (256, 256) for crisp visibility at all sizes.
    scale = 352.0 / 64.0
    tx = 256.0 - 32.0 * scale
    ty = 256.0 - 33.0 * scale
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
    scale = 54.0 / 64.0
    tx = 30.651
    ty = 60.312
    emblem = "\n".join(
        render_svg_path(kind, color, data, sw, indent="    ")
        for kind, color, data, sw in EMBLEM_COLOR_PATHS
    )
    immich_paths = "\n".join(
        f'  <path fill="{WORDMARK_IMMICH_COLOR}" d="{d}" />' for d in IMMICH_GLYPHS
    )
    home_paths = "\n".join(
        f'  <path fill="{WORDMARK_HOME_COLOR}" d="{d}" />' for d in HOME_GLYPHS
    )
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720" viewBox="0 0 320 180">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="320" y2="180" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1B2238" />
      <stop offset="55%" stop-color="#141824" />
      <stop offset="100%" stop-color="#171426" />
    </linearGradient>
    <radialGradient id="glowBlue" cx="72" cy="86" r="115" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#4B6EE8" stop-opacity="0.18" />
      <stop offset="100%" stop-color="#4B6EE8" stop-opacity="0" />
    </radialGradient>
    <radialGradient id="glowViolet" cx="275" cy="145" r="120" gradientUnits="userSpaceOnUse">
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
{immich_paths}
{home_paths}
</svg>
"""


def play_feature_graphic_svg():
    # 1024x500 Google Play Feature Graphic (24-bit RGB, no alpha).
    # Keeps all core branding and copy well inside Play Store's central safe zone.
    emblem_scale = 1.48
    emblem_tx = 72.0
    emblem_ty = 112.0

    # Place the vector wordmark cleanly beside the emblem (visual vertical center ~161).
    word_scale = 2.02
    word_tx = 182.0 - 93.81 * word_scale
    word_ty = 162.0 - 91.8 * word_scale

    emblem = "\n".join(
        render_svg_path(kind, color, data, sw, indent="    ")
        for kind, color, data, sw in EMBLEM_COLOR_PATHS
    )
    immich_paths = "\n".join(
        f'    <path fill="{WORDMARK_IMMICH_COLOR}" d="{d}" />' for d in IMMICH_GLYPHS
    )
    home_paths = "\n".join(
        f'    <path fill="{WORDMARK_HOME_COLOR}" d="{d}" />' for d in HOME_GLYPHS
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
{immich_paths}
{home_paths}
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
    parser = argparse.ArgumentParser(description="Generate ImmichHome app and Play Store artwork.")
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
