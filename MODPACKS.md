# SayIt for modpacks: your own sentences

From **SayIt 1.3.0**, a modpack, datapack or command block can ask players a sentence of its own, for moments SayIt does
not know about: boarding a Create train, entering a custom dimension, finishing a quest. SayIt shows the sentence,
listens and scores it like its own sentences (XP on success, never a penalty).

## 1. Add the texts

Sentences are ordinary language keys, `sayitenglish.s.<name>.<n>`, numbered from `0`. Put them in a resource pack
(or KubeJS `assets`) under `assets/sayitenglish/lang/`, one file per language:

`en_us.json`
```json
{
  "sayitenglish.s.train.0": "I am riding the train.",
  "sayitenglish.s.train.1": "The next stop is %s."
}
```

`es_es.json`
```json
{
  "sayitenglish.s.train.0": "Voy en tren.",
  "sayitenglish.s.train.1": "La próxima parada es %s."
}
```

- SayIt picks one of the numbered texts at random.
- `%s` is replaced by the item you pass to the command, in the learned language. When you ask without an item, only
  the texts without `%s` are used; if every text has `%s`, the player is not asked.
- **A player is only asked in a language that has the text.** Someone learning Japanese is not asked a sentence that
  only exists in `en_us.json` (nothing is kept or punished, the question is just skipped).
- Keep sentences short and natural: they are spoken out loud.

## 2. Ask it

```
/sayitenglish ask <players> <name> [item]
```

Examples:
```
/sayitenglish ask @p train
/sayitenglish ask @a[distance=..10] train minecraft:rail
execute as @a[tag=on_train] run sayitenglish ask @s train
```

- Needs permission level 2 (operators, command blocks, functions, the console).
- `<name>`: letters `a-z`, digits, `_` and `.`, for example `train` or `mypack.quest_done`.
- The command returns how many players were asked, so a command block or function can check it.
- A player is **not** asked (the command says why) when they are answering another question, have paused SayIt,
  have not chosen a language yet, or play with a SayIt older than 1.3.0.

There is no cooldown on this command: you decide how often to ask. Once every few minutes per player is plenty.


## Experimental random pickup challenges on Fabric 1.21.5

Install the same build on the server and each client. In a test world, run
`/sayitenglish random_settings` as an operator, set the time and score, and enable random pickup challenges.
The mode uses the server's language list for each qualifying pickup. Items without an available translation
and speech route are released without a challenge penalty. Disabling every language allows
ordinary pickup. When enabled for a compatible client, the mode takes over from the original automatic questions.
The menu can ask at every pickup or permanently unlock each item type after the first correct answer. Unlocks
are specific to the player and world, apply regardless of the language drawn, and are kept in
`sayitenglish/pickup-unlocks` when switching back to every pickup.

The client begins downloading missing recognition models and built-in voices for the enabled languages in the
background when joining. It updates that list when an operator changes the languages. Dedicated servers skip
the introduction and the language picker. A pickup that needs an asset which is still downloading is released
without penalty. The pickup prompt appears in a small panel at the top of the HUD, so the player can keep
moving and looking around. Press the displayed listen key to hear the item, or choose local or server voice
with the on-screen key prompts when Simple Voice Chat is offered. While pickup challenges are enabled, the teacher
does not comment on gameplay and the original automatic questions are suppressed.

Open **Downloads** in `/sayitenglish random_settings` to see the status of each enabled language for an
online player. Search by Minecraft username or use the arrows to switch players. Recognition and built-in
pronunciation are shown separately, with progress when the file size is known. The panel updates automatically
with reports from compatible clients. Reports contain language codes and download status and are kept in memory
while the player is connected. The server checks operator permissions on every request.

The original world item stays in its chunk while a challenge is queued or running. A disconnect or restart releases
the reservation back into the world. Delivery writes a debit record before atomically saving the player's inventory
and receipt. If Minecraft restarts with an older save of the item entity, the debit is replayed once against it.
Keep `sayitenglish/pickup-debits` with the world and player data in the same backup. The log retains one small
record per source entity and database repair, independent backup restoration, storage failures, and hard power loss
can require manual recovery. Atomic replacement requires a filesystem that supports it.

### Optional Simple Voice Chat recognition

Install Simple Voice Chat for Minecraft 1.21.5 on the server and participating clients. Enable **Server voice**
in `/sayitenglish random_settings`. Install the model files under `config/sayitenglish/models` on the server,
or let SayIt download the enabled recognition models in the background when starting or updating the rules.
Install the language tables under `config/sayitenglish/server-lang/<namespace>/<locale>.json`.
The preparation script below can extract the tables from a Minecraft client installation and from any supplied
mod JARs or resource packs. Restart the server after changing the tables. [Simple Voice Chat 2.5.30 for Fabric 1.21.5](https://modrinth.com/plugin/simple-voice-chat/version/fabric-1.21.5-2.5.30)

The challenge offers a server choice when the player is connected to voice chat and the server has the model and
translation. Each player clicks **Use server voice chat** to consent for that challenge, then speaks through their
usual voice chat controls. SayIt processes the audio in RAM and computes the score on the server. Voice Chat's
ordinary routing still applies, so other players may hear audio according to Voice Chat's settings. The player can
close the challenge to withdraw consent. The recognizer handles up to two concurrent server sessions and releases
items without penalty when the service is unavailable. The local option continues to report a score from the client,
which a modified client can falsify.

For multiplayer verification, try a stack with custom components and a partially full inventory, then test multiple
rapid pickups and a second player touching a reserved stack. Verify an accepted answer, timeout, model failure,
death, disconnection, and restart. Also check that a non-operator cannot change the rules.

## Offline speech files for AutoModpack and Fabric 1.21.5

Run `python3 scripts/prepare_automodpack.py --languages en,it,ja` with Python 3.11 or later to see the file plan
for those languages. Use `--languages all` for the whole catalog. To configure a server, add `--server`,
`--sayit-jar`, and either `--model-dir` pointing at downloaded archives or `--download` to fetch missing ones.
Pass `--asset-index` and `--client-jar` from the Minecraft 1.21.5 installation to also prepare server-side
translation files. Any additional mod JAR or resource pack can be added with `--translations-from`.

```bash
python3 scripts/prepare_automodpack.py --languages en,it,ja \
  --server /path/to/server --sayit-jar /path/to/sayit.jar --download \
  --asset-index /path/to/assets/indexes/24.json --client-jar /path/to/1.21.5.jar
```

The script validates the files and updates only the selected entries in AutoModpack's `syncedFiles`. It writes a
SHA-256 inventory at `config/sayitenglish/sayit-pack.json` and keeps the server language tables out of the
client sync. Use the existing Fabric API installation in your modpack. Review the licenses in the tables below
before hosting the model archives. Recognition models and pronunciation voices are separate downloads.

To configure the paths by hand, put the original archives and model files in the server directory below.

```text
config/sayitenglish/models/<Vosk model>.zip
config/sayitenglish/models/ggml-model-q5_0.bin
config/sayitenglish/models/ggml-small-q5_1.bin
config/sayitenglish/models/voices/<voice archive>.tar.bz2
```

Append these entries to the existing `syncedFiles` array in `automodpack/automodpack-server.json`. [AutoModpack
configuration](https://github.com/Skidamek/AutoModpack/wiki/Configuration)

```json
[
  "/config/sayitenglish/models/vosk-model-*.zip",
  "/config/sayitenglish/models/ggml-model-q5_0.bin",
  "/config/sayitenglish/models/ggml-small-q5_1.bin",
  "/config/sayitenglish/models/voices/vits-piper-*.tar.bz2",
  "/config/sayitenglish/models/voices/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
]
```

Distribute the SayIt JAR through your existing mods rule. The clients need room for the archives, extracted Vosk and
voice models, and temporary extraction files. The Whisper files are read in place. Each speech engine keeps one
loaded model. Switching between languages that share a model reuses it, while switching between distinct models
still incurs a load.

### Recognition files

Download the original ZIPs from the [Vosk model catalog](https://alphacephei.com/vosk/models). Check the license
entry for each archive you plan to redistribute. The Vosk catalogs list about 967 MB of ZIP files for this set.

| Language codes | Vosk ZIP | Catalog size | Catalog license |
| --- | --- | ---: | --- |
| en | `vosk-model-small-en-us-0.15.zip` | 40 MB | Apache 2.0 |
| de | `vosk-model-small-de-0.15.zip` | 45 MB | Apache 2.0 |
| es | `vosk-model-small-es-0.42.zip` | 39 MB | Apache 2.0 |
| fr | `vosk-model-small-fr-0.22.zip` | 41 MB | Apache 2.0 |
| it | `vosk-model-small-it-0.22.zip` | 48 MB | Apache 2.0 |
| pt | `vosk-model-small-pt-0.3.zip` | 31 MB | Apache 2.0 |
| ru | `vosk-model-small-ru-0.22.zip` | 45 MB | Apache 2.0 |
| tr | `vosk-model-small-tr-0.3.zip` | 35 MB | Apache 2.0 |
| zh, zh-TW | `vosk-model-small-cn-0.22.zip` | 42 MB | Apache 2.0 |
| ja | `vosk-model-small-ja-0.22.zip` | 48 MB | Apache 2.0 |
| ko | `vosk-model-small-ko-0.22.zip` | 82 MB | Apache 2.0 |
| pl | `vosk-model-small-pl-0.22.zip` | 50 MB | Apache 2.0 |
| uk | `vosk-model-small-uk-v3-nano.zip` | 73 MB | Apache 2.0 |
| nl | `vosk-model-small-nl-0.22.zip` | 39 MB | Apache 2.0 |
| cs | `vosk-model-small-cs-0.4-rhasspy.zip` | 44 MB | MIT |
| vi | `vosk-model-small-vn-0.4.zip` | 32 MB | Apache 2.0 |
| ca | `vosk-model-small-ca-0.4.zip` | 42 MB | Apache 2.0 |
| eo | `vosk-model-small-eo-0.42.zip` | 42 MB | Apache 2.0 |
| hi | `vosk-model-small-hi-0.22.zip` | 42 MB | Apache 2.0 |
| kk | `vosk-model-small-kz-0.42.zip` | 58 MB | Apache 2.0 |
| uz | `vosk-model-small-uz-0.22.zip` | 49 MB | Apache 2.0 |

| Language codes | Whisper file | Approximate size | Source and listed license |
| --- | --- | ---: | --- |
| no | `ggml-model-q5_0.bin` | 55 MB | [NB-Whisper base, Apache 2.0](https://huggingface.co/NbAiLab/nb-whisper-base/resolve/main/ggml-model-q5_0.bin) |
| hu, sv, fi, da, el, fil, ar, yue, et | `ggml-small-q5_1.bin` | 190 MB | [whisper.cpp, MIT](https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin) |

### Pronunciation files

Use the voice archive names below from the [Sherpa-ONNX release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models).
Check the voice model licenses and required notices before redistributing them. The full set of listed voice archives
occupies about 645 MB before extraction. The built-in voice loader has native targets for Windows x86-64,
Linux x86-64, macOS x86-64, and macOS ARM64.

| Language codes | Voice archive |
| --- | --- |
| en | `vits-piper-en_US-lessac-medium-int8.tar.bz2` |
| tr | `vits-piper-tr_TR-dfki-medium-int8.tar.bz2` |
| de | `vits-piper-de_DE-thorsten-medium-int8.tar.bz2` |
| es | `vits-piper-es_ES-davefx-medium-int8.tar.bz2` |
| fr | `vits-piper-fr_FR-siwis-medium-int8.tar.bz2` |
| it | `vits-piper-it_IT-paola-medium-int8.tar.bz2` |
| pt | `vits-piper-pt_BR-faber-medium-int8.tar.bz2` |
| pl | `vits-piper-pl_PL-gosia-medium-int8.tar.bz2` |
| ru | `vits-piper-ru_RU-irina-medium-int8.tar.bz2` |
| uk | `vits-piper-uk_UA-ukrainian_tts-medium-int8.tar.bz2` |
| zh, zh-TW | `vits-piper-zh_CN-xiao_ya-medium-int8.tar.bz2` |
| sv | `vits-piper-sv_SE-lisa-medium-int8.tar.bz2` |
| fi | `vits-piper-fi_FI-harri-medium-int8.tar.bz2` |
| hu | `vits-piper-hu_HU-anna-medium-int8.tar.bz2` |
| no | `vits-piper-no_NO-talesyntese-medium-int8.tar.bz2` |
| nl | `vits-piper-nl_NL-pim-medium-int8.tar.bz2` |
| da | `vits-piper-da_DK-talesyntese-medium-int8.tar.bz2` |
| el | `vits-piper-el_GR-rapunzelina-low-int8.tar.bz2` |
| ar | `vits-piper-ar_JO-kareem-medium-int8.tar.bz2` |
| kk | `vits-piper-kk_KZ-issai-high-int8.tar.bz2` |
| cs | `vits-piper-cs_CZ-jirka-medium-int8.tar.bz2` |
| vi | `vits-piper-vi_VN-vais1000-medium-int8.tar.bz2` |
| ca | `vits-piper-ca_ES-upc_ona-medium-int8.tar.bz2` |
| hi | `vits-piper-hi_IN-priyamvada-medium-int8.tar.bz2` |
| ja, ko, et, fil, eo, uz | `sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2` |

The shared Supertonic voice uses Indonesian for `fil`, Croatian for `eo`, and Turkish for `uz`. Check how these
approximations sound before enabling the languages. Cantonese (`yue`) has no registered built-in voice and the
multilingual Whisper model hears it as Chinese. Test speech quality separately from text availability.

On a fresh client, check that AutoModpack downloads the files to the specified paths, then test model loading,
microphone input, and the pronunciation button with networking disabled. Include a second run after reconnecting
to confirm AutoModpack keeps the same files. Run these checks on each operating system in the pack's support list.
