"""
Builds the Octocraft Modrinth pack (.mrpack): the mod jar from build/libs as an override, plus the extra mods in
EXTRAS (Distant Horizons, JEI, Ritchie's Betsy Ross and its dependencies), each pinned to an exact Modrinth version
with its hash.

    ./gradlew build
    python tools/build_mrpack.py [out_dir]

The pack installs in the Modrinth App (and on Modrinth's server hosting, which installs the server side of a pack:
Octocraft and Distant Horizons). It also ships a small Distant Horizons
config that turns DH's self-updater off, so every player stays on the pinned, tested version.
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
MC, LOADER = "1.21.1", "neoforge"

# project slug -> (exact version number on Modrinth, env)
EXTRAS = {
    "distanthorizons": ("3.4.0-1.21.1", {"client": "required", "server": "optional"}),
    "jei": ("19.76.1.484", {"client": "required", "server": "optional"}),
    "mezzconfig": ("0.7.3", {"client": "required", "server": "optional"}),   # JEI needs it (not listed on Modrinth)
    # Ritchie's Betsy Ross (flags) and the chain it needs, on both sides
    "betsy-ross": ("3.1.1+mc.1.21.1-neoforge", {"client": "required", "server": "required"}),
    "immersive-paintings": ("0.8.2+1.21.1", {"client": "required", "server": "required"}),
    "fzzy-config": ("0.7.7+fix1+1.21+neoforge", {"client": "required", "server": "required"}),
    "kotlin-for-forge": ("5.13.0", {"client": "required", "server": "required"}),
}

DH_CONFIG = """# Octocraft pack: keep Distant Horizons on the pack's pinned version (no self-updates).
[client]
	[client.advanced]
		[client.advanced.autoUpdater]
			enableAutoUpdater = false
			enableSilentUpdates = false
[common]
	[common.worldGenerator]
		# the Earth map is pre-built on a vanilla generator: generating would draw made-up vanilla land,
		# so far terrain comes only from the map's real saved chunks
		chunkGeneratorMode = "PRE_EXISTING_ONLY"
"""


def props():
    out = {}
    for line in open(os.path.join(ROOT, "gradle.properties"), encoding="utf-8"):
        m = re.match(r"\s*([\w.]+)\s*=\s*(.*?)\s*$", line)
        if m:
            out[m.group(1)] = m.group(2)
    return out


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def modrinth_file(slug, number):
    q = f"?loaders=%5B%22{LOADER}%22%5D&game_versions=%5B%22{MC}%22%5D"
    versions = json.loads(get(f"https://api.modrinth.com/v2/project/{slug}/version{q}"))
    for v in versions:
        if v["version_number"] == number:
            f = next((f for f in v["files"] if f["primary"]), v["files"][0])
            return f
    raise SystemExit(f"{slug} {number} not found on Modrinth for {LOADER} {MC}")


def main():
    p = props()
    version = p["mod_version"]
    out_dir = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "build", "mrpack")
    os.makedirs(out_dir, exist_ok=True)
    jar = os.path.join(ROOT, "build", "libs", f"octocraft-{version}.jar")
    if not os.path.exists(jar):
        raise SystemExit(f"{jar} missing: run ./gradlew build first")

    files = []
    for slug, (number, env) in EXTRAS.items():
        f = modrinth_file(slug, number)
        data = get(f["url"])                       # verify the hashes Modrinth gives against the real file
        if hashlib.sha512(data).hexdigest() != f["hashes"]["sha512"]:
            raise SystemExit(f"{slug}: sha512 mismatch")
        files.append({
            "path": "mods/" + f["filename"],
            "hashes": {"sha1": hashlib.sha1(data).hexdigest(), "sha512": f["hashes"]["sha512"]},
            "env": env,
            "downloads": [f["url"]],
            "fileSize": len(data),
        })
        print(f"{slug} {number}: {f['filename']} ({len(data) // 1024} KB)")

    index = {
        "formatVersion": 1,
        "game": "minecraft",
        "versionId": version,
        "name": f"Octocraft {version}",
        "summary": "Nation builder of the age of steam and the rifle (1850-1880): towns, economy, railways, "
                   "armies and navies. With Distant Horizons.",
        "files": files,
        "dependencies": {"minecraft": MC, "neoforge": p["neo_version"]},
    }
    out = os.path.join(out_dir, f"Octocraft-{version}.mrpack")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("modrinth.index.json", json.dumps(index, indent=1))
        z.write(jar, f"overrides/mods/octocraft-{version}.jar")
        z.writestr("overrides/config/DistantHorizons.toml", DH_CONFIG)
    print(f"wrote {out} ({os.path.getsize(out) // (1024 * 1024)} MB)")


if __name__ == "__main__":
    main()
