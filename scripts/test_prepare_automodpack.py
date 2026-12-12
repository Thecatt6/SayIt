import json
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
import zipfile

import prepare_automodpack as pack


class PackTest(unittest.TestCase):
    def test_shared_models_and_missing_voice(self):
        models, locales = pack.catalog()
        self.assertEqual(len(models), len(locales))
        self.assertEqual(len(pack.selected_models(models, ("zh", "zh-TW"))), 2)
        self.assertEqual(sum(m.kind == "whisper" for m in pack.selected_models(models, ("hu", "sv", "fi"))), 1)
        self.assertFalse(any(m.kind == "voice" for m in models["yue"]))

    def test_install_preserves_existing_rules_and_rejects_incomplete_models(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            config = root / pack.AUTOMODPACK
            old = {"syncedFiles": ["/mods/*.jar", "/custom.txt"], "modpackName": "test"}
            pack.write_json(config, old)
            models, locales = pack.catalog()
            model = next(m for m in models["en"] if m.kind == "vosk")
            archive = root / "incoming" / model.path.name
            archive.parent.mkdir()
            args = SimpleNamespace(server=root, model_dir=archive.parent, sayit_jar=None,
                    asset_index=None, client_jar=None, translations_from=[], download=False)
            with zipfile.ZipFile(archive, "w") as stream:
                stream.writestr("model/am/final.mdl", "fixture")
            with self.assertRaisesRegex(ValueError, "incomplete"):
                pack.prepare(args, ["en"], [model], locales)
            self.assertEqual(json.loads(config.read_text()), old)
            with zipfile.ZipFile(archive, "a") as stream:
                stream.writestr("model/conf/model.conf", "fixture")
            pack.prepare(args, ["en"], [model], locales)
            pack.prepare(args, ["en"], [model], locales)
            updated = json.loads(config.read_text())
            self.assertEqual(updated["syncedFiles"], old["syncedFiles"] + ["/" + model.path.as_posix()])
            self.assertTrue((root / model.path).is_file())
            manifest = json.loads((root / pack.PACK_MANIFEST).read_text())
            self.assertEqual(manifest["sha256"][model.path.as_posix()], pack.digest(archive))


if __name__ == "__main__":
    unittest.main()
