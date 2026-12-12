#!/usr/bin/env python3
"""Stage and verify the SayIt offline pack from the models declared in this checkout."""

import argparse
from dataclasses import dataclass
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import shutil
import tempfile
import urllib.request
import zipfile


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/spicesfire/sayitenglish"
MODELS = Path("config/sayitenglish/models")
SERVER_LANG = Path("config/sayitenglish/server-lang")
PACK_MANIFEST = Path("config/sayitenglish/sayit-pack.json")
AUTOMODPACK = Path("automodpack/automodpack-server.json")
VOSK = "https://alphacephei.com/vosk/models/"
VOICE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"


@dataclass(frozen=True)
class Model:
    path: Path
    source: str
    kind: str
    size: int | None = None

    def verify(self, file):
        if not file.is_file():
            raise ValueError(f"Missing file: {file}")
        if self.size is not None and file.stat().st_size != self.size:
            raise ValueError(f"Unexpected size: {file}")
        if self.kind == "vosk":
            with zipfile.ZipFile(file) as archive:
                corrupt = archive.testzip()
                if corrupt is not None:
                    raise ValueError(f"Corrupt Vosk ZIP member: {corrupt}")
                files = set()
                for entry in archive.infolist():
                    name = PurePosixPath(entry.filename.replace("\\", "/"))
                    if name.is_absolute() or ".." in name.parts:
                        raise ValueError(f"Invalid ZIP entry: {entry.filename}")
                    if not entry.is_dir() and entry.file_size:
                        files.add(name)
                for name in files:
                    if name.name != "final.mdl":
                        continue
                    if name.parent.name == "am" and name.parent.parent / "conf/model.conf" in files:
                        return
                    if name.parent / "mfcc.conf" in files:
                        return
                raise ValueError(f"Vosk model files are incomplete: {file}")
        else:
            with file.open("rb") as stream:
                magic = stream.read(4)
            if self.kind == "whisper" and (magic not in (b"lmgg", b"ggml") or file.stat().st_size < 1_000_000):
                raise ValueError(f"Incomplete or invalid Whisper model: {file}")
            if self.kind == "voice" and not magic.startswith(b"BZh"):
                raise ValueError(f"Invalid voice archive: {file}")


def catalog():
    """Use the game registry and Piper's real archive names as the source of truth."""
    langs = (JAVA / "Languages.java").read_text(encoding="utf-8")
    voices = (JAVA / "client/Piper.java").read_text(encoding="utf-8")
    models = {}
    locales = {}
    for code, locale, name in re.findall(r'vosk\("([^"]+)", "([^"]+)", "[^"]+", "([^"]+)"\)', langs):
        filename = name + ".zip"
        locales[code] = locale
        models[code] = [Model(MODELS / filename, VOSK + filename, "vosk")]
    for code, locale, url in re.findall(r'new Lang\("([^"]+)", List.of\("([^"]+)"\), "[^"]+", "",\s*"([^"]+)"\)', langs):
        locales[code] = locale
        models[code] = [Model(MODELS / url.rsplit("/", 1)[-1], url, "whisper")]
    if len(models) != len(re.findall(r'^\s*(?:vosk\(|new Lang\()', langs, re.MULTILINE)):
        raise ValueError("Update the pack generator to match the language registry")
    for code, name, size in re.findall(r'\bv\("([^"]+)", "([^"]+)", (\d+), (?:true|false)\)', voices):
        filename = f"vits-piper-{name}.tar.bz2"
        models[code].append(Model(MODELS / "voices" / filename, VOICE + filename, "voice", int(size)))
    shared = re.search(r'ST_ARCHIVE = "([^"]+)"', voices)[1]
    size = int(re.search(r'ST_SIZE = (\d+)', voices)[1])
    for code in re.findall(r'\bst\("([^"]+)", "[^"]+"\)', voices):
        models[code].append(Model(MODELS / "voices" / shared, VOICE + shared, "voice", size))
    return models, locales


def selected_models(models, codes):
    return sorted({model for code in codes for model in models[code]}, key=lambda model: model.path.as_posix())


def sources_from_archives(archives, locales):
    translations = {}
    for source in archives:
        with zipfile.ZipFile(source) as archive:
            for entry in archive.infolist():
                match = re.fullmatch(r"assets/([a-z0-9_.-]+)/lang/([a-z0-9_]+)\.json", entry.filename)
                if match and match[2] in locales and entry.file_size <= 16_000_000:
                    namespace, locale = match.groups()
                    where = SERVER_LANG / namespace / f"{locale}.json"
                    translations.setdefault(where, {}).update(json.loads(archive.read(entry)))
    return translations


def translations_from_client(asset_index, client_jar, archives, locales):
    translations = sources_from_archives([client_jar, *archives], locales)
    index = json.loads(asset_index.read_text(encoding="utf-8"))["objects"]
    objects = asset_index.parent.parent / "objects"
    for locale in sorted(locales):
        where = SERVER_LANG / "minecraft" / f"{locale}.json"
        entry = index.get(f"minecraft/lang/{locale}.json")
        if entry:
            sha = entry["hash"]
            file = objects / sha[:2] / sha
            if not file.is_file() or digest(file, "sha1") != sha:
                raise ValueError(f"Missing or damaged Minecraft language asset: {locale}")
            base = json.loads(file.read_text(encoding="utf-8"))
            base.update(translations.get(where, {}))
            translations[where] = base
        if where not in translations:
            raise ValueError(f"The Minecraft installation has no language asset: {locale}")
    return translations


def stage_models(models, args, staging):
    files = {}
    for model in models:
        dest = staging / model.path
        candidates = [args.server / model.path]
        if args.model_dir:
            candidates.insert(0, args.model_dir / model.path.relative_to(MODELS))
        source = next((path for path in candidates if path.is_file()), None)
        if source is None and args.download:
            print(f"Downloading {model.path.name}", flush=True)
            dest.parent.mkdir(parents=True, exist_ok=True)
            with urllib.request.urlopen(model.source, timeout=60) as response, dest.open("wb") as stream:
                shutil.copyfileobj(response, stream)
            source = dest
        if source is None:
            raise ValueError(f"Missing {model.path.name}. Source {model.source}")
        model.verify(source)
        files[model.path] = source
    return files


def read_config(server):
    path = server / AUTOMODPACK
    if not path.is_file():
        raise ValueError(f"Start AutoModpack once so that {path} exists")
    data = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(data.get("syncedFiles"), list):
        raise ValueError(f"Invalid syncedFiles array in {path}")
    return data


def prepare(args, codes, models, locales):
    config = read_config(args.server)
    if args.sayit_jar is not None:
        with zipfile.ZipFile(args.sayit_jar) as archive:
            metadata = json.loads(archive.read("fabric.mod.json"))
            if metadata.get("id") != "sayitenglish" or "1.21.5" not in str(metadata["depends"]["minecraft"]):
                raise ValueError("The supplied JAR is not SayIt for Fabric 1.21.5")
    if bool(args.asset_index) != bool(args.client_jar):
        raise ValueError("--asset-index and --client-jar must be used together")
    translations = {}
    if args.asset_index:
        translations = translations_from_client(args.asset_index, args.client_jar, args.translations_from,
                {locales[code] for code in codes})
    with tempfile.TemporaryDirectory(prefix="sayit-pack-") as work:
        files = stage_models(models, args, Path(work))
        if args.sayit_jar:
            files[Path("mods") / args.sayit_jar.name] = args.sayit_jar
        for path, source in files.items():
            copy(source, args.server / path)
        for path, data in translations.items():
            write_json(args.server / path, data)
        # Keep server-side language tables out of the client sync.
        sync = ["/" + path.as_posix() for path in files]
        manifest = args.server / PACK_MANIFEST
        prior_sync = set(json.loads(manifest.read_text(encoding="utf-8")).get("sync", [])) if manifest.is_file() else set()
        config["syncedFiles"] = list(dict.fromkeys([entry for entry in config["syncedFiles"] if entry not in prior_sync] + sync))
        write_json(args.server / AUTOMODPACK, config)
        write_json(manifest, {
            "minecraft": "1.21.5",
            "languages": codes,
            "sync": sync,
            "sha256": {path.as_posix(): digest(args.server / path) for path in files},
            "serverTranslations": sorted(path.as_posix() for path in translations),
        })
        print(f"Prepared {len(files)} synced files and {len(translations)} server language tables")


def digest(file, algorithm="sha256"):
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, algorithm).hexdigest()


def copy(source, dest):
    if source.resolve() == dest.resolve():
        return
    replace(dest, lambda temp: shutil.copyfile(source, temp))


def write_json(path, data):
    text = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    replace(path, lambda temp: temp.write_text(text, encoding="utf-8"))


def replace(path, writer):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as handle:
        temp = Path(handle.name)
    try:
        writer(temp)
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--languages", default="all", help="Comma-separated SayIt codes, or all")
    parser.add_argument("--server", type=Path, help="AutoModpack server directory. Omit to print the file plan")
    parser.add_argument("--model-dir", type=Path, help="Directory holding the original model and voice archives")
    parser.add_argument("--download", action="store_true", help="Download missing archives from their original publishers")
    parser.add_argument("--sayit-jar", type=Path, help="Copy a built Fabric 1.21.5 SayIt JAR into the pack")
    parser.add_argument("--asset-index", type=Path, help="Installed Minecraft 1.21.5 assets/indexes/<id>.json")
    parser.add_argument("--client-jar", type=Path, help="Installed Minecraft 1.21.5 client JAR")
    parser.add_argument("--translations-from", type=Path, action="append", default=[], help="Additional mod JAR or resource pack, in override order")
    args = parser.parse_args()
    try:
        models, locales = catalog()
        codes = sorted(models) if args.languages == "all" else list(dict.fromkeys(args.languages.split(",")))
        unknown = set(codes).difference(models)
        if unknown:
            raise ValueError(f"Unknown language codes: {', '.join(sorted(unknown))}")
        files = selected_models(models, codes)
        if args.server is None:
            print(json.dumps({
                "languages": {code: locales[code] for code in codes},
                "files": [{"path": model.path.as_posix(), "url": model.source, "kind": model.kind} for model in files],
                "withoutBuiltInVoice": [code for code in codes if not any(model.kind == "voice" for model in models[code])],
            }, indent=2))
        else:
            prepare(args, codes, files, locales)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
