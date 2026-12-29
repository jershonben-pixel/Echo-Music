# Firma oficial de DJ Capuchino Music

Toda versión publicada (Latest, botón rojo Actualizar, página de descarga y QR)
debe ir firmada con **la misma llave oficial**. Si una versión sale firmada con
otra llave, Android no la deja actualizar encima de la instalada y el usuario
ve que la app "no es compatible". Esto ya pasó varias veces; esta es la regla
fija para que no se repita.

## Certificado oficial

- ApplicationId: `com.jershonzablov.djcapuchino`
- Certificado: CN=DJ Capuchino, O=Jershon Zablov, C=MX
- SHA-256 del certificado:
  `ca5c6d2e3b82a5598b8310f53d217491d0f030579ec830779e28b9e1b5e61ff4`
- Esquema fijado: **solo firma v2** (`enableV2Signing = true`, v1/v3/v4 en
  `false` en `app/build.gradle.kts`), igual que 1.4.13.13 y 1.4.13.14.
  No refirmar el APK después con apksigner ni cambiar de esquema entre
  versiones.

Verificado el 2026-12-29 descargando los APK públicos: 1.4.13.11, .12, .13,
.14 y .15 comparten ese certificado; .13/.14 van solo v2 y .11/.12/.15 v2+v3.

## Cómo firma el CI

- El workflow **Android CI** (`.github/workflows/android-build.yml`) decodifica
  el keystore desde los secrets de GitHub (`KEYSTORE_BASE64`, `STORE_PASSWORD`,
  `KEY_ALIAS`, `KEY_PASSWORD`) a `keystore.jks` y compila
  `assembleUniversalGmsRelease`. Esa es la única ruta oficial de publicación:
  Publish Release toma el artefacto de ese CI.
- **Nunca** publicar un APK firmado con la llave debug ni con un keystore
  generado en el momento. Antes, si faltaba `keystore.jks`, Gradle firmaba
  release con la llave debug en silencio; desde 1.4.13.16 el build release
  **falla** si falta el keystore oficial, para que eso no vuelva a pasar.
- Los workflows `fix-*` que compilan y publican por su cuenta deben usar los
  mismos secrets y el mismo esquema v2, sin refirmar con apksigner. Si un
  workflow no puede garantizar eso, no debe publicar Latest.

## Antes de publicar cada versión

1. `versionCode` mayor que el de la Latest anterior y `versionName` nuevo.
2. CI verde del commit exacto que se publica.
3. Verificar el APK final con `apksigner verify --verbose --print-certs`:
   esquema v2 en true y certificado SHA-256 igual al oficial de arriba.
4. Publicar como Latest (no prerelease) con un solo asset
   `DJ-Capuchino-Music-<versión>.apk`.
5. No anunciar la versión hasta que el asset esté adjunto en la release.

Si el certificado no coincide, **no publicar**: corregir la firma primero.
Una versión mal firmada obliga al usuario a desinstalar, y eso es justo lo que
esta regla evita.
