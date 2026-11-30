#!/usr/bin/env python3
"""Nakłada zmiany FajneJava na źródła Amethyst-Android.
Użycie: python3 scripts/apply.py <katalog_amethyst>"""
import os, shutil, sys

root = sys.argv[1]
here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

def patch(path, pairs):
    p = os.path.join(root, path)
    s = open(p, encoding='utf-8').read()
    for old, new in pairs:
        if old not in s:
            sys.exit(f"[apply] Nie znaleziono w {path}: {old!r}")
        s = s.replace(old, new)
    open(p, 'w', encoding='utf-8').write(s)
    print(f"[apply] zmieniono {path}")

# 1. pliki nakładki (ikony, FajneSetup, mody, servers.dat)
overlay = os.path.join(here, 'overlay')
for d, _, files in os.walk(overlay):
    for f in files:
        src = os.path.join(d, f)
        dst = os.path.join(root, os.path.relpath(src, overlay))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copy2(src, dst)
        print(f"[apply] skopiowano {os.path.relpath(src, overlay)}")

# 2. nazwa i identyfikator aplikacji
PKG = 'pl.fajnejava.launcher'
patch('app_pojavlauncher/build.gradle', [
    ('applicationId "org.angelauramc.amethyst"', f'applicationId "{PKG}"'),
    ("applicationIdSuffix '.debug'", "// applicationIdSuffix usunięty (FajneJava)"),
    ('"Amethyst (Debug)"', '"FajneJava"'),
    ("'org.angelauramc.amethyst.scoped.gamefolder.debug'", f"'{PKG}.scoped.gamefolder'"),
    ("'org.angelauramc.amethyst.scoped.controlfolder.debug'", f"'{PKG}.scoped.controlfolder'"),
    ("'org.angelauramc.amethyst.debug'", f"'{PKG}'"),
])

# 3. automatyczna instalacja profilu przy starcie
patch('app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/LauncherActivity.java', [
    ('mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);',
     'mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);\n'
     '        net.kdt.pojavlaunch.fajne.FajneSetup.run(this);'),
])
print("[apply] gotowe")
