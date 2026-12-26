#!/usr/bin/env python3
"""
Generates ImmichHome's original launcher icon, monochrome icon, and Android TV banner as vector
drawables — with zero external fetches and zero third-party brand artwork.

    python3 tools/app-art/make_app_art.py

Writes:
- app/src/main/res/drawable/ic_launcher_foreground.xml: original geometric house-roof & gallery
  landscape emblem, 60dp wide, centered in the 108dp adaptive icon safe zone.
- app/src/main/res/drawable/ic_launcher_monochrome.xml: single-color silhouette for Android 13+
  themed icons.
- app/src/main/res/drawable/banner.xml: 320x180dp Android TV banner pairing the ImmichHome emblem
  with the "ImmichHome" wordmark (outlines derived from SIL OFL-licensed Liberation Sans Bold)
  on a twilight slate gradient background.
"""

from pathlib import Path

DRAWABLES = Path(__file__).resolve().parents[2] / "app/src/main/res/drawable"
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


def render_path(kind, color, data, stroke_width, indent="        "):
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
        lines += render_path(kind, color, data, sw)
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
        lines += render_path(kind, color, data, sw)
    lines.append("    </group>")
    for d in IMMICH_GLYPHS:
        lines += render_path("fill", WORDMARK_IMMICH_COLOR, d, 0, indent="    ")
    for d in HOME_GLYPHS:
        lines += render_path("fill", WORDMARK_HOME_COLOR, d, 0, indent="    ")
    lines += ["</vector>", ""]
    return "\n".join(lines)


(DRAWABLES / "banner.xml").write_text(banner_xml())
(DRAWABLES / "ic_launcher_foreground.xml").write_text(icon_xml(EMBLEM_COLOR_PATHS))
(DRAWABLES / "ic_launcher_monochrome.xml").write_text(icon_xml(EMBLEM_MONO_PATHS))
print(f"Wrote banner.xml, ic_launcher_foreground.xml, and ic_launcher_monochrome.xml in {DRAWABLES}")
