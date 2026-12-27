# Branding

**English** | [한국어](README.ko.md)

The logos of Fog of War Labs and SC4J, and the launcher art (icon and banner) of the example mods.

<p align="center">
  <img src="sc4j-logo-512.png" alt="SC4J logo" width="160">
  &nbsp;&nbsp;
  <img src="fogofwarlabs-logo-512.png" alt="Fog of War Labs logo" width="160">
</p>

## Files

| File | Contents |
|---|---|
| `fogofwarlabs-logo.svg` | Fog of War Labs logo, source |
| `fogofwarlabs-logo-512.png`, `fogofwarlabs-logo-1024.png` | Fog of War Labs logo, 512 and 1024 pixels square (organization avatar) |
| `sc4j-logo.svg` | SC4J logo, source |
| `sc4j-logo-512.png`, `sc4j-logo-1024.png` | SC4J logo, 512 and 1024 pixels square (repository social preview) |
| `sc4j-banner.svg` | SC4J banner, source (950 x 150) |
| `sc4j-banner-950x150.png`, `sc4j-banner-1900x300.png` | SC4J banner, 950 x 150 and 1900 x 300 pixels (repository and social banner) |
| `example-mod/icon.svg`, `example-mod/banner.svg` | launcher icon and banner of the example mod |
| `example-client-mod/icon.svg`, `example-client-mod/banner.svg` | launcher icon and banner of the example client mod |

Copies in the build:

| Copy | Source |
|---|---|
| `sc4j-launcher/src/main/resources/.../ui/theme/images/sc4j-logo-512.png` and `fogofwarlabs-logo-512.png` | the 512 pixel PNG files here, unchanged |
| `mods/example/src/main/resources/meta/icon.png` and `banner.png` | `example-mod/icon.svg` and `example-mod/banner.svg` |
| `mods/example-client/src/main/resources/meta/icon.png` and `banner.png` | `example-client-mod/icon.svg` and `example-client-mod/banner.svg` |

## Colours

| Element | Colours |
|---|---|
| steel | `#f6faff` .. `#26394f` |
| ground | `#14614a` / `#0a3a2b` |
| grid | `#3fd39a` |
| accent cyan | `#38d6ff` |
| J | `#b9f3ff` .. `#1477c9` |

## Mod art

The launcher shows a mod's icon in the mod list and on the mod's banner card.

The banner card is 128 pixels high. The launcher scales the banner to cover it, centered, and crops the sides or the top and bottom.

The launcher draws the icon, the mod name and the version line over the lower left of the banner, on a dark gradient. Keep that part dark.

## Exporting PNG

The SVGs use masks and filters. Render them with a browser engine, not with ImageMagick's built-in SVG renderer.

| Image | Size (pixels) |
|---|---|
| logo | 512 x 512 and 1024 x 1024 |
| mod icon | 512 x 512 |
| mod banner | 1740 x 256 |
| SC4J banner | 950 x 150 and 1900 x 300 |

1. For a size `W x H`, write a page next to the SVG that shows it at that size:

   ```html
   <!doctype html><html><body style="margin:0;background:transparent"><img src="<image>.svg" width="W" height="H" style="display:block"></body></html>
   ```

2. Take a transparent screenshot of the page with a Chromium-based browser (Chrome, Chromium or Edge) in headless mode:

   ```text
   <browser> --headless=new --disable-gpu --hide-scrollbars --allow-file-access-from-files --default-background-color=00000000 --window-size=W,H --screenshot=<out>.png <page>.html
   ```
