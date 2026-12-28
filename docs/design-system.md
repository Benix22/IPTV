# IPTV ME — Sistema de diseño (Fase 1)

Implementado en XML (sin Compose). Todo vive en `android/app/src/main/res`.

## Tokens
- **Color** (`values/colors.xml`): `primary` #F5B928, `background` #090B10, `surface_token` #121722, `card` #202938, `text_primary` #F5F6FA, `text_secondary` #929BAC, `success` #35C98A, `error` #EF6262, `info` #5A8DEE, más `focus_ring`, `focus_fill`, `scrim*`.
  Los nombres antiguos (`accent`, `bg`, `surface`, `surface2`, `text`, `muted`, `rail`) son alias; el código nuevo usa los nombres nuevos.
- **Dimensiones** (`values/dimens.xml`): espaciado `space_*` (escala de 4dp), radios `radius_*` (tarjeta 12dp, botón 18dp), `touch_min` 48dp, tamaños de texto, duraciones de animación.
- **Foco** (`animator/focus_scale.xml`): escala 1.04 en 180 ms, aplicada con `stateListAnimator` a `item_card` e `item_home`. Aro blanco de 3dp en los fondos `*_bg`.

## Reglas
1. No escribir colores en hexadecimal en layouts ni drawables: usar `@color/...`.
2. No escribir radios en dp sueltos en drawables: usar `@dimen/radius_*`.
3. Todo elemento enfocable por D-pad debe tener un estado `state_focused` visible.
4. Objetivos táctiles de 48dp como mínimo en pantallas nuevas.
