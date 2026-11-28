#!/usr/bin/env python3
"""
Merges Better Glass Breaking, Immersive Ballistic, TACZ Dynamic Bulletholes and TACZ Sound Attracts Zombies into the
jar built from this project, producing ONE jar that Forge loads as five mods.

Their classes, assets, data and mixin configs are copied unchanged; only metadata is combined:
  - META-INF/mods.toml: this project's file + the [[mods]]/[[mixins]]/[[dependencies.*]] blocks of the others
  - META-INF/accesstransformer.cfg: all access transformers concatenated
  - META-INF/MANIFEST.MF: MixinConfigs of all jars joined
Entries that already exist with different content keep THIS project's version and are reported.

Usage: python3 merge_mods.py <built-jar> [--sources <merge.zip | folder of jars>]
The built jar is replaced in place. Running it twice is harmless.
"""
import glob
import io
import os
import sys
import zipfile

SKIP = {"META-INF/MANIFEST.MF"}
SIGNATURES = (".SF", ".RSA", ".DSA", ".EC")


def split_header(text):
    lines = text.splitlines()
    for i, line in enumerate(lines):
        if line.lstrip().startswith("[["):
            return lines[:i], lines[i:]
    return lines, []


def manifest_value(data, key):
    text = data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")
    out, current = [], None
    for line in text.split("\n"):
        if line.startswith(" ") and current is not None:
            current += line[1:]
        else:
            if current is not None:
                out.append(current)
            current = line
    if current is not None:
        out.append(current)
    prefix = key + ":"
    for line in out:
        if line.startswith(prefix):
            return line[len(prefix):].strip()
    return ""


def rewrite_manifest(data, key, value):
    text = data.decode("utf-8", "replace").replace("\r\n", "\n").replace("\r", "\n")
    kept, skipping = [], False
    for line in text.split("\n"):
        if line.startswith(key + ":"):
            skipping = True
            continue
        if skipping and line.startswith(" "):
            continue
        skipping = False
        if line.strip():
            kept.append(line)
    full = key + ": " + value
    wrapped, first = [], True
    while full:
        chunk = full[:70] if first else full[:69]
        wrapped.append(chunk if first else " " + chunk)
        full = full[len(chunk):]
        first = False
    return ("\r\n".join(kept + wrapped) + "\r\n\r\n").encode("utf-8")


def load_sources(path):
    """Returns [(name, bytes)] for every jar in a folder or inside a zip."""
    out = []
    if os.path.isdir(path):
        for f in sorted(glob.glob(os.path.join(path, "*.jar"))):
            with open(f, "rb") as fh:
                out.append((os.path.basename(f), fh.read()))
    elif os.path.isfile(path):
        with zipfile.ZipFile(path) as z:
            for n in sorted(z.namelist()):
                if n.lower().endswith(".jar") and not n.endswith("/"):
                    out.append((os.path.basename(n), z.read(n)))
    return out


def main():
    args = sys.argv[1:]
    sources_path = None
    if "--sources" in args:
        i = args.index("--sources")
        sources_path = args[i + 1]
        del args[i:i + 2]
    if not args:
        sys.exit("usage: merge_mods.py <built-jar> [--sources <merge.zip|folder>]")
    built = args[0]
    if sources_path is None:
        sources_path = "merge.zip" if os.path.isfile("merge.zip") else "merge"
    sources = load_sources(sources_path)
    if not sources:
        sys.exit("no jars found in " + sources_path)

    entries, order = {}, []
    with zipfile.ZipFile(built) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            entries[info.filename] = z.read(info.filename)
            order.append(info.filename)

    if "META-INF/glassbreakcompat.merged" in entries:
        print("already merged, nothing to do")
        return

    mods_toml = entries["META-INF/mods.toml"].decode("utf-8")
    at_lines = []
    if "META-INF/accesstransformer.cfg" in entries:
        at_lines += entries["META-INF/accesstransformer.cfg"].decode("utf-8").splitlines()
    manifest = entries.get("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n\r\n")
    mixin_configs = [c.strip() for c in manifest_value(manifest, "MixinConfigs").split(",") if c.strip()]

    conflicts = []
    for name, blob in sources:
        added = 0
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            if "META-INF/MANIFEST.MF" in z.namelist():
                for c in manifest_value(z.read("META-INF/MANIFEST.MF"), "MixinConfigs").split(","):
                    c = c.strip()
                    if c and c not in mixin_configs:
                        mixin_configs.append(c)
            for info in z.infolist():
                fn = info.filename
                if info.is_dir() or fn in SKIP or fn.upper().endswith(SIGNATURES):
                    continue
                data = z.read(fn)
                if fn == "META-INF/mods.toml":
                    header, body = split_header(data.decode("utf-8-sig"))
                    mods_toml = mods_toml.rstrip() + "\n\n# ---- merged from " + name + " ----\n" + "\n".join(body) + "\n"
                    continue
                if fn == "META-INF/accesstransformer.cfg":
                    at_lines += ["# from " + name] + data.decode("utf-8-sig").splitlines()
                    continue
                if fn in entries:
                    if entries[fn] != data:
                        conflicts.append((name, fn))
                    continue
                entries[fn] = data
                order.append(fn)
                added += 1
        print("merged %s: %d entries added" % (name, added))

    if mixin_configs:
        if "META-INF/MANIFEST.MF" not in entries:
            order.insert(0, "META-INF/MANIFEST.MF")
        entries["META-INF/MANIFEST.MF"] = rewrite_manifest(manifest, "MixinConfigs", ",".join(mixin_configs))
        print("MixinConfigs:", ", ".join(mixin_configs))
    entries["META-INF/mods.toml"] = mods_toml.encode("utf-8")
    entries["META-INF/glassbreakcompat.merged"] = ("merged: " + ", ".join(n for n, _ in sources) + "\n").encode()
    order.append("META-INF/glassbreakcompat.merged")
    if at_lines:
        if "META-INF/accesstransformer.cfg" not in entries:
            order.append("META-INF/accesstransformer.cfg")
        entries["META-INF/accesstransformer.cfg"] = ("\n".join(at_lines) + "\n").encode("utf-8")

    with zipfile.ZipFile(built, "w", zipfile.ZIP_DEFLATED) as z:
        for fn in order:
            z.writestr(fn, entries[fn])
    for name, fn in conflicts:
        print("conflict (kept this project's copy): %s  [%s]" % (fn, name))
    print("wrote", built)


if __name__ == "__main__":
    main()
