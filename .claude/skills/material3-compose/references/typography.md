# Type scale (material3 1.5.0)

`Typography()` defaults. Font family for every style: `FontFamily.SansSerif`.
Weights: regular is `FontWeight.Normal` (400), medium is `FontWeight.Medium`
(500). Tracking is letter spacing.

| Style | Size | Line height | Weight | Tracking |
|---|---|---|---|---|
| `displayLarge` | 57sp | 64sp | regular | -0.2sp |
| `displayMedium` | 45sp | 52sp | regular | 0sp |
| `displaySmall` | 36sp | 44sp | regular | 0sp |
| `headlineLarge` | 32sp | 40sp | regular | 0sp |
| `headlineMedium` | 28sp | 36sp | regular | 0sp |
| `headlineSmall` | 24sp | 32sp | regular | 0sp |
| `titleLarge` | 22sp | 28sp | regular | 0sp |
| `titleMedium` | 16sp | 24sp | medium | 0.2sp |
| `titleSmall` | 14sp | 20sp | medium | 0.1sp |
| `bodyLarge` | 16sp | 24sp | regular | 0.5sp |
| `bodyMedium` | 14sp | 20sp | regular | 0.2sp |
| `bodySmall` | 12sp | 16sp | regular | 0.4sp |
| `labelLarge` | 14sp | 20sp | medium | 0.1sp |
| `labelMedium` | 12sp | 16sp | medium | 0.5sp |
| `labelSmall` | 11sp | 16sp | medium | 0.5sp |

Notes:

- Sizes are in `sp`, so they follow the user's font scale. Do not convert
  them to `dp`, and test long pt-BR labels at large font scales.
- `android/app/src/main/java/app/beverageinventory/ui/theme/Type.kt` copies
  every style of `Typography()` and sets the bundled Montserrat on it, so the
  sizes, line heights, weights and tracking above stay. Changes to the type
  scale or the typeface are decided in `docs/design/DESIGN.md`.
- The `*Emphasized` styles belong to the M3 Expressive APIs and are out of
  scope for this skill.
