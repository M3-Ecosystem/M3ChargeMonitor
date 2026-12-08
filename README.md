# M3 Charge Monitor

App Android (Kotlin, Jetpack Compose) qui affiche en temps réel la **puissance réelle** reçue pendant la charge, le **pic de la session**, la **vitesse de charge** et une **estimation de fin de charge**. Interface : thème **ReadYouTheme** du design system [M3DS](https://github.com/M3-Ecosystem/M3DesignSystem) (sous-module `m3ds`).

## Compilation
Tout se fait avec **GitHub Actions** (onglet *Actions* → *Build APK*) : R8 est activé (réduction du code et des ressources). Un tag `vX.Y.Z` publie l'APK dans les *Releases*.

Secrets attendus pour signer l'APK : `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Sans eux, l'APK est signé avec la clé debug.

## Licence
GPL-3.0 (le design system reprend du code de ReadYou). Voir `LICENSE` et `m3ds/NOTICE.md`.
