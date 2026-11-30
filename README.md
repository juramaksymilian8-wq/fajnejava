# FajneJava

Launcher Minecraft: Java Edition na Androida, przygotowany pod serwer **fajnemc.pl**.

Przy pierwszym uruchomieniu sam tworzy profil **FajneJava 1.20.2** (Fabric) z modami:
- **Easyfajne** – autorynek / auto-skup z panelem (`/easyfajne menu`)
- **Fabric API**

oraz dodaje serwer **fajnemc.pl** na liście serwerów.

## Instalacja
1. Wejdź w zakładkę **Releases** i pobierz najnowszy plik `FajneJava-x.y.z.apk`.
2. Otwórz go na telefonie i zezwól na instalację z nieznanych źródeł.
3. Uruchom FajneJava, zaloguj się kontem Microsoft (wymagane kupione Minecraft: Java Edition) i kliknij **Graj**.

Wymagania: Android 8+, zalecane 6 GB RAM lub więcej.

## Jak to jest zbudowane
FajneJava to nakładka na otwarty launcher [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)
(następca PojavLaunchera). GitHub Actions pobiera Amethyst w wersji z pliku `UPSTREAM_COMMIT`,
nakłada zmiany z folderu `overlay/` skryptem `scripts/apply.py` i buduje APK.

## Licencja i autorzy
Kod launchera: © zespół AngelAuraMC / PojavLauncherTeam i współtwórcy, licencja **GNU LGPL v3** (plik `LICENSE`).
Pełne źródła Amethyst: https://github.com/AngelAuraMC/Amethyst-Android (commit w `UPSTREAM_COMMIT`).
Minecraft jest znakiem towarowym Mojang Studios. FajneJava nie jest powiązane z Mojang ani Microsoft.

## FajneJava na komputer (Windows)
Folder `desktop/` to własny launcher w Javie (Swing + FlatLaf): logowanie Microsoft, automatyczna instalacja
Minecraft 1.20.2 + Fabric + Java 17 (z serwerów Mojang/Fabric), mody Easyfajne i Fabric API, serwer fajnemc.pl.
Instalator `.exe` i wersja przenośna `.zip` są w zakładce Releases (`pc-v…`).
