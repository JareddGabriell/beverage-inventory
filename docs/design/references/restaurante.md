# Reference: restaurante

| Field | Value |
|---|---|
| Source type | `client-brand` |
| Origin | https://restaurantepantanal.com.br/cascavel/ (URL given by the human in the session) |
| Captured | 2026-12-07 |
| Platform | Web desktop 1440px and web 375px (phone emulation, device scale 2) |
| Input | `capture-url.mjs`, one page, no links followed, no forms, no login |
| Tools | `capture-url.mjs` with Playwright 1.65.2 and Chromium 159.0.8154.6, `styles.py`, `palette.py` (footer gradient and overlay only), `contrast.py` |

Colors, logo and name may be used in the product. The logo is left out for
now: it will come from an SVG later. Photos and texts of the site are not
used.

## Screens

The captures stay in `design-inputs/restaurante/` (git-ignored).

| File in `design-inputs/restaurante/` | Screen | Size (px) | Scale | How obtained |
|---|---|---|---|---|
| `desktop.png` | Full home page of the location | 1440x3050 | 1x, 1440 CSS px wide | `capture-url.mjs` |
| `mobile-375.png` | Same page on a phone viewport | 750x7764 | 2x, 375 CSS px wide | `capture-url.mjs` |
| `desktop-styles.json`, `mobile-375-styles.json` | Computed styles of 468 and 373 visible elements | | | `capture-url.mjs` |

The page declares `width=device-width, initial-scale=1`, so on the 375px
capture 1 CSS px = 1 dp (sp for text), exact. The sizes below come from that
capture unless they say desktop.

## Palette

`exact` is a computed style. `sampled` is read from screenshot pixels with
`palette.py` (sRGB, lossless PNG from the capture).

| Hex | Value | Where it appears | Share or count | Notes |
|---|---|---|---|---|
| #0D4B34 | exact | Header background (`div`, 375x58 on the phone, 1440x106 on desktop) | 9.8% of the painted background area (phone), 16 elements | The header green. Also the card title bands, the filled buttons, the carousel dots, the base of the footer bottom bar, and the text color of the main headings |
| #FFFFFF | exact | Page background; text on the green surfaces | 85.9% of the painted background area; 30 text elements | |
| #4BA48C | exact | Header call-to-action button and menu toggle (phone); active navigation item text (desktop) | 2 background elements, 1 text element | Lighter green of the brand |
| #00703F | exact | One highlighted word in a heading (the location name) | 1 text element | Accent green for text on white |
| #303030 | exact | Card body text | 18 text elements | Main body gray |
| #313131 | exact | Paragraphs of the history and location sections | 5 text elements | Same role as #303030 |
| #464646 | exact | Third-level heading | 1 text element | |
| #4D4D4D | exact | Section subtitle, uppercase | 1 text element | |
| #E2E2E2 | exact | 2px border of one decorative element | 1 element | Divider gray |
| #000000 at 34% | exact | Overlay on the footer bottom bar | 1 element | Painted over #0D4B34 |
| #083122 | sampled | Footer bottom bar as painted (#0D4B34 under the 34% black overlay) | 100% of a 150x30 px region (desktop) | Composite, not a declared color |
| #48A088 | sampled | Top of the footer gradient (a background image, so not in the computed colors) | 100% of a 300x6 px row (desktop) | Close to #4BA48C |
| #11513A | sampled | Bottom of the footer gradient | 100% of a 300x6 px row (desktop) | Close to #0D4B34 |
| #000000 at 23% | exact | Circular markers over the map | 8 elements | Decorative |
| #25D366 | exact | Floating chat button, bottom right | 1 element | WhatsApp's own brand color, not the restaurant's |
| #CC3366, #69727D | exact | Visually hidden elements (1x1 px skip link and icon labels) | 1 and 2 elements | Not visible on the page; listed for completeness |

Not recorded: the WordPress preset colors (`--wp--preset--color--*`) and
`--swiper-theme-color`, which the page declares but does not paint, and the
colors inside photos and slider images (the hero headline is part of an
image).

## Typography

Sizes in sp, exact (375px capture). Both web fonts loaded in the capture
(`document.fonts`): TuskerGrotesk weight 600, and Montserrat weights 500,
600 and 700. `-apple-system` appears only on icon elements and the hidden
skip link.

| Role seen | Family | Size | Weight | Line height | Where |
|---|---|---|---|---|---|
| Page title, uppercase | TuskerGrotesk | 28.125 | 600 | 33.75 | h1, color #0D4B34 |
| Section title | TuskerGrotesk | 24.375 | 600 | 24.375 | h2, color #0D4B34 |
| Section title, smaller | TuskerGrotesk | 19.125 | 600 | 22.95 | h2, color #0D4B34 |
| Third-level heading, uppercase | TuskerGrotesk | 20.625 | 600 | 20.625 | h3, color #464646, accent word #00703F |
| Card title, uppercase | TuskerGrotesk | 16.875 | 600 | 16.875 | White on #0D4B34 |
| Main button label, uppercase | TuskerGrotesk | 16.875 | 600 | 20.25 | White on #0D4B34 |
| Header button label, uppercase | TuskerGrotesk | 13.125 | 600 | 15.75 | White on #4BA48C |
| Small button label, uppercase, letter spacing 1 | TuskerGrotesk | 11.25 | 600 | 13.5 | White on #0D4B34 |
| Body paragraph | Montserrat | 13.125 | 500 | 17.6 | #313131 |
| Card body, regular and bold | Montserrat | 12 | 500 and 700 | 18 | #303030 |
| Section subtitle, uppercase | Montserrat | 11.25 | 500 | 11.25 | #4D4D4D |
| Footer links, letter spacing 0.7 | Montserrat | 16.125 and 16.875 | 500 | 20 | White on the footer gradient |
| Footer contact lines | Montserrat | 13.125 | 500 | 19.69 | White on the footer gradient |

On desktop the same styles are larger (for example the page title is
36px), so they are not used for dp.

Licensing, for the typeface decision: Montserrat is published on Google
Fonts under the SIL Open Font License. TuskerGrotesk is not on Google Fonts;
its license for use inside an app was not checked.

## Density and spacing

Values in dp, exact (375px capture, 1 CSS px = 1 dp).

| Measure | Value | Where |
|---|---|---|
| Header height | 58 | Phone (106 on desktop) |
| Header horizontal padding | 7.5 | Phone |
| Header call-to-action button | 98x32, padding 8/15, radius 3 | Phone |
| Menu toggle | 33x33, radius 3 | Phone |
| Main filled button | 266x44, padding 12/24, radius 3 | Phone |
| Small filled buttons | height 38, padding 12/24, radius 3 | Phone |
| Card corner radius | 15 | Product cards |
| Card image height | 152 | Product cards |
| Card title band | height 43, padding 13/10 | Product cards |
| Image corner radius | 12 | Location photos |
| Floating chat button | 50x50 | Bottom right |
| Most used spacing values | 10 (79 uses), 20 (62), 5 (40), 17 (29), 7.5 (20) | Padding, margin and gap; most are off the 4dp grid |

## Observed patterns

- **Navigation:** a solid green top bar with the logo at the start, a
  highlighted call-to-action button in the lighter green, and a menu (a
  hamburger toggle on the phone, horizontal uppercase links on desktop with
  the active item in #4BA48C).
- **Lists:** no plain lists; products are cards in a horizontal carousel
  with arrows and dot indicators.
- **Cards:** white card with 15dp corners and a soft shadow, a photo on top,
  a green title band with uppercase white text, then centered body text.
- **Sheets:** none.
- **Empty states:** none.
- **Other:** a floating chat button in WhatsApp green at the bottom right;
  a hero image slider; a footer with a green gradient from #48A088 to
  #11513A and white text; no forms, search or loading states.

## Translation to Material 3

This source is a website, not an iOS app; the rows below use
`.claude/skills/design-references/references/ios-to-m3.md` only where it
has an equivalent.

| Pattern here | Material 3 in Compose | Notes |
|---|---|---|
| Solid green top bar | `TopAppBar` (table: navigation bar, standard title) | Container color is a `DESIGN.md` decision |
| Floating chat button | `FloatingActionButton` (table: floating add button) | Our app opens WhatsApp from the order screen; the color is an open question |
| Product card with photo and title band | Not in the table. `Card` (the table names it for grouped content) | Our catalog has no photos |
| Carousel with dots | Not in the table | Not needed by our screens |
| Uppercase condensed headings | Not in the table. A typography decision | See open questions |

## Contrast

Pairs computed with `contrast.py --pairs`. Text kind: WCAG large text needs
24px, or 18.66px at bold (700); the TuskerGrotesk weight here is 600, so only
the 28px title is checked as large.

| Pair | Foreground | Background | Ratio | Minimum | Result |
|---|---|---|---|---|---|
| white-on-header-green | #FFFFFF | #0D4B34 | 10.12:1 | 4.5:1 (text) | pass |
| green-heading/white(h1-28px) | #0D4B34 | #FFFFFF | 10.12:1 | 3:1 (large) | pass |
| green-heading/white(h2-19px) | #0D4B34 | #FFFFFF | 10.12:1 | 4.5:1 (text) | pass |
| body-303030/white | #303030 | #FFFFFF | 13.19:1 | 4.5:1 (text) | pass |
| body-313131/white | #313131 | #FFFFFF | 13.00:1 | 4.5:1 (text) | pass |
| subtitle-4D4D4D/white | #4D4D4D | #FFFFFF | 8.45:1 | 4.5:1 (text) | pass |
| h3-464646/white | #464646 | #FFFFFF | 9.43:1 | 4.5:1 (text) | pass |
| accent-00703F/white | #00703F | #FFFFFF | 6.19:1 | 4.5:1 (text) | pass |
| white-on-light-green-button | #FFFFFF | #4BA48C | 3.00:1 | 4.5:1 (text) | FAIL |
| light-green-nav/header-green | #4BA48C | #0D4B34 | 3.37:1 | 4.5:1 (text) | FAIL |
| white-on-footer-top(sampled) | #FFFFFF | #48A088 | 3.15:1 | 4.5:1 (text) | FAIL |
| white-on-footer-bottom(sampled) | #FFFFFF | #11513A | 9.28:1 | 4.5:1 (text) | pass |
| white-on-bottom-bar(sampled) | #FFFFFF | #083122 | 14.25:1 | 4.5:1 (text) | pass |
| light-green-button/header-green | #4BA48C | #0D4B34 | 3.37:1 | 3:1 (ui) | pass |
| header-green/white | #0D4B34 | #FFFFFF | 10.12:1 | 3:1 (ui) | pass |

White on #4BA48C reaches 3:1 exactly, which would pass only as large text.
Adjusted values are a step 2 (`DESIGN.md`) task.

## Open questions

- Brand color: the human decided that the brand color is the restaurant
  green. Is it the header green #0D4B34 (as primary, or as the seed of a
  generated scheme), and what role, if any, does #4BA48C or #00703F take?
- #4BA48C fails AA with white text (3.00:1) and as text on #0D4B34
  (3.37:1). If it becomes a container color, does it take dark text, or is
  it adjusted?
- Typeface: Montserrat (OFL) for body text, TuskerGrotesk for headings
  (license not checked), or the M3 default (Roboto)?
- Uppercase condensed headings: carry them into the app, or keep sentence
  case from the M3 type scale?
- The "send order on WhatsApp" action: brand green or WhatsApp green
  (#25D366, a third-party brand color)?
- Corner radius: 3dp on the site's buttons, 15dp on its cards, versus the M3
  default shapes.
- The logo comes later as an SVG; where it appears is not decided.
