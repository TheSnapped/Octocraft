"""
Builds a plain zip of the Octocraft pack for players without the Modrinth App: mods/ and config/ to drop into
.minecraft, plus a README with the steps (install NeoForge, copy the folders, add the one mod that may not be
re-shared). Made from the .mrpack that tools/build_mrpack.py wrote.

    python tools/build_manual_zip.py [release_dir]

Mods whose licence forbids passing their jar around (Fzzy Config, TDL-M: only via a Modrinth/CurseForge manifest)
are left out; the README links their official Modrinth download instead.
"""
import hashlib
import io
import json
import os
import re
import sys
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UA = "octocraft-reference-fetch/1.0"
SERVER = "octocraft.modrinth.gg"
# jars the player has to fetch themselves: filename prefix -> Modrinth project slug
NO_REDISTRIBUTION = {"fzzy_config": "fzzy-config"}


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def main():
    version = re.search(r"mod_version=(\S+)", open(os.path.join(ROOT, "gradle.properties"), encoding="utf-8").read()).group(1)
    out_dir = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "build", "mrpack")
    pack = os.path.join(out_dir, f"Octocraft-{version}.mrpack")
    if not os.path.exists(pack):
        raise SystemExit(f"{pack} missing: run tools/build_mrpack.py first")
    src = zipfile.ZipFile(pack)
    index = json.loads(src.read("modrinth.index.json"))
    neoforge = index["dependencies"]["neoforge"]
    mc = index["dependencies"]["minecraft"]

    out = os.path.join(out_dir, f"Octocraft-{version}-manual-install.zip")
    manual = []
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for f in index["files"]:
            if f.get("env", {}).get("client") == "unsupported":
                continue
            name = os.path.basename(f["path"])
            skip = next((slug for pre, slug in NO_REDISTRIBUTION.items() if name.startswith(pre)), None)
            if skip:
                manual.append((name, skip, f["downloads"][0]))
                continue
            data = get(f["downloads"][0])
            if hashlib.sha1(data).hexdigest() != f["hashes"]["sha1"]:
                raise SystemExit(f"hash mismatch for {name}")
            z.writestr("mods/" + name, data)
            print("mods/" + name, len(data) // 1024, "KB")
        for n in src.namelist():                     # the mod jar and the configs the pack ships
            for pre in ("overrides/", "client-overrides/"):
                if n.startswith(pre) and not n.endswith("/"):
                    z.writestr(n[len(pre):], src.read(n))
                    print(n[len(pre):])
        steps = "\n".join(f"     - {name}\n       {url}\n       (or from https://modrinth.com/mod/{slug}/versions , the NeoForge {mc} version)"
                          for name, slug, url in manual)
        z.writestr("README.txt", f"""OCTOCRAFT {version} - install without the Modrinth App
=====================================================

Minecraft {mc} with NeoForge {neoforge}. Server: {SERVER}

1. Install NeoForge {neoforge}
   - Run the official Minecraft Launcher once with Minecraft {mc} (so the version is downloaded).
   - Download the NeoForge installer:
     https://maven.neoforged.net/releases/net/neoforged/neoforge/{neoforge}/neoforge-{neoforge}-installer.jar
   - Double-click it (it needs Java; the launcher's Java works, or install Java 21 from https://adoptium.net),
     choose "Install client", OK.

2. Copy this zip's folders into your Minecraft folder
   - Windows: press Win+R, type %appdata%\\.minecraft and press Enter.
     macOS: ~/Library/Application Support/minecraft   Linux: ~/.minecraft
   - Copy the "mods" and "config" folders from this zip in there (merge with existing folders).
     If you already had other mods for other versions in "mods", move them out first.

3. Download {"this mod" if len(manual) == 1 else "these mods"} yourself (its licence doesn't allow sharing the file) and put {"it" if len(manual) == 1 else "them"} in the "mods" folder too:
{steps}

4. Start the Minecraft Launcher, pick the "neoforge-{neoforge}" installation (Installations tab, or the
   drop-down next to Play), and press Play. Give it at least 6 GB of memory if you can: Installations ->
   edit -> More options -> JVM arguments, change -Xmx2G to -Xmx6G.

5. Multiplayer -> Add Server -> {SERVER}

Other launchers: Prism Launcher, ATLauncher and CurseForge-free launchers can import the
Octocraft-{version}.mrpack file directly (Add instance -> Import), which does all of the above for you.

Updating: when a new Octocraft version comes out, replace the octocraft-*.jar in "mods" with the new one
(and any other files the new zip lists).
""")
    print("wrote", out, os.path.getsize(out) // (1024 * 1024), "MB")


if __name__ == "__main__":
    main()
