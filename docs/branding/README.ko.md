# 브랜딩

[English](README.md) | **한국어**

Fog of War Labs와 SC4J의 로고, 그리고 예제 모드의 런처 그림(아이콘과 배너)입니다.

<p align="center">
  <img src="sc4j-logo-512.png" alt="SC4J 로고" width="160">
  &nbsp;&nbsp;
  <img src="fogofwarlabs-logo-512.png" alt="Fog of War Labs 로고" width="160">
</p>

## 파일

| 파일 | 내용 |
|---|---|
| `fogofwarlabs-logo.svg` | Fog of War Labs 로고, 원본 |
| `fogofwarlabs-logo-512.png`, `fogofwarlabs-logo-1024.png` | Fog of War Labs 로고, 512와 1024픽셀 정사각형(조직 아바타) |
| `sc4j-logo.svg` | SC4J 로고, 원본 |
| `sc4j-logo-512.png`, `sc4j-logo-1024.png` | SC4J 로고, 512와 1024픽셀 정사각형(저장소 소셜 미리보기) |
| `sc4j-banner.svg` | SC4J 배너, 원본(950 x 150) |
| `sc4j-banner-950x150.png`, `sc4j-banner-1900x300.png` | SC4J 배너, 950 x 150과 1900 x 300픽셀(저장소와 소셜 배너) |
| `example-mod/icon.svg`, `example-mod/banner.svg` | 예제 모드의 런처 아이콘과 배너 |
| `example-client-mod/icon.svg`, `example-client-mod/banner.svg` | 예제 클라이언트 모드의 런처 아이콘과 배너 |

빌드에 있는 복사본:

| 복사본 | 원본 |
|---|---|
| `sc4j-launcher/src/main/resources/.../ui/theme/images/sc4j-logo-512.png`와 `fogofwarlabs-logo-512.png` | 여기 있는 512픽셀 PNG 파일 그대로 |
| `mods/example/src/main/resources/meta/icon.png`와 `banner.png` | `example-mod/icon.svg`와 `example-mod/banner.svg` |
| `mods/example-client/src/main/resources/meta/icon.png`와 `banner.png` | `example-client-mod/icon.svg`와 `example-client-mod/banner.svg` |

## 색

| 요소 | 색 |
|---|---|
| 스틸 | `#f6faff` .. `#26394f` |
| 지면 | `#14614a` / `#0a3a2b` |
| 격자 | `#3fd39a` |
| 강조 청록 | `#38d6ff` |
| J | `#b9f3ff` .. `#1477c9` |

## 모드 그림

런처는 모드 목록과 모드의 배너 카드에 모드 아이콘을 보여 줍니다.

배너 카드의 높이는 128픽셀입니다. 런처는 배너를 카드를 덮도록 키우거나 줄여 가운데에 두고, 양옆이나 위아래를 잘라 냅니다.

런처는 배너 왼쪽 아래에 어두운 그라데이션을 깔고 아이콘, 모드 이름, 버전 줄을 그립니다. 그 부분은 어둡게 둡니다.

## PNG 내보내기

SVG는 마스크와 필터를 씁니다. ImageMagick의 내장 SVG 렌더러가 아니라 브라우저 엔진으로 렌더합니다.

| 이미지 | 크기(픽셀) |
|---|---|
| 로고 | 512 x 512와 1024 x 1024 |
| 모드 아이콘 | 512 x 512 |
| 모드 배너 | 1740 x 256 |
| SC4J 배너 | 950 x 150과 1900 x 300 |

1. 크기 `W x H`마다, SVG 옆에 그 크기로 보여 주는 페이지를 씁니다.

   ```html
   <!doctype html><html><body style="margin:0;background:transparent"><img src="<image>.svg" width="W" height="H" style="display:block"></body></html>
   ```

2. Chromium 기반 브라우저(Chrome, Chromium, Edge)를 헤드리스 모드로 실행해 그 페이지의 투명 스크린숏을 찍습니다.

   ```text
   <browser> --headless=new --disable-gpu --hide-scrollbars --allow-file-access-from-files --default-background-color=00000000 --window-size=W,H --screenshot=<out>.png <page>.html
   ```
