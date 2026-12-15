#!/usr/bin/env python3
"""Interactive Codespaces helper: Quran Lab setup step 2 and local key storage.
Never receives secrets as command-line arguments; never prints API responses or
credentials. The developer runs it in their own authenticated Codespace.
It does not build, judge recitations, or claim runtime qualification.
"""
import getpass
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
SKILL_ROOT = "https://sdk.quranlab.ai/skills/quranlab-sdk/"
API = "https://api.quranlab.ai"
APP = "com.quransafeguard.hifz.tajweedformer75"
REPO = "applicreation0-web/quran-hafidh"
BRANCH = "work/haafidh-210-code75-tajweedformer"
TOOL = "ChatGPT"
VERSION = "3.1.35"
SKILL = ".agents/skills/quranlab-sdk/SKILL.md"

def stop(message):
    print(message, flush=True)
    raise SystemExit(1)

def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args],
                          capture_output=True, text=True)

def public_get(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read()

def call(token, path, body=None):
    request = urllib.request.Request(
        API + path, data=json.dumps(body).encode() if body is not None else None,
        headers={"Authorization": "Bearer " + token,
                 "Content-Type": "application/json",
                 "x-quranlab-skill": VERSION})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            result = json.load(response)
    except urllib.error.HTTPError as error:
        stop("Quran Lab HTTP " + str(error.code) + " : " + path.split("?")[0])
    except urllib.error.URLError:
        stop("Connexion Quran Lab impossible.")
    if not isinstance(result, dict):
        stop("Réponse Quran Lab inattendue.")
    if isinstance(result.get("skill_version"), dict) and result["skill_version"].get("outdated"):
        stop("Skill mis à jour par Quran Lab : relire la procédure avant de continuer.")
    return result

def main():
    if git("branch", "--show-current").stdout.strip() != BRANCH:
        stop("Arrêt : sélectionner la branche code 75.")
    if git("check-ignore", "-q", "local.properties").returncode:
        stop("Arrêt : local.properties doit être ignoré par Git.")
    print("1/4 — Contrôle du skill officiel.")
    if public_get(SKILL_ROOT + "VERSION").decode().strip() != VERSION:
        stop("Nouvelle version du skill : actualisation requise.")
    manifest = json.loads(public_get(SKILL_ROOT + "manifest.json"))
    entries = [item for item in manifest.get("files", [])
               if item.get("path", "").rsplit("/", 1)[-1] == "SKILL.md"]
    if len(entries) != 1:
        stop("Manifest inattendu : aucun fichier installé.")
    entry = entries[0]
    url = entry.get("url", "")
    if not url.startswith(SKILL_ROOT):
        stop("Origine du skill non autorisée.")
    raw = public_get(url)
    if hashlib.sha256(raw).hexdigest().lower() != entry.get("sha256", "").lower():
        stop("Empreinte du skill incorrecte.")
    print("Skill vérifié, version " + VERSION)
    print("2/4 — Vérification du compte et de la configuration Android.")
    token = getpass.getpass("Jeton temporaire Quran Lab (qls_v1_) : ").strip()
    if not token.startswith("qls_v1_"):
        stop("Le jeton de setup est requis.")
    query = urllib.parse.urlencode({"tool": TOOL})
    setup = call(token, "/v1/setup?" + query)
    guide = call(token, "/v1/setup/model?" +
                 urllib.parse.urlencode({"sdk": "4.0.0", "tool": TOOL}))
    if not guide.get("products"):
        stop("Guide SDK incomplet.")
    organisations = setup.get("organisations") or setup.get("organizations") or []
    if isinstance(organisations, dict):
        organisations = list(organisations.values())
    for organisation in organisations:
        if not isinstance(organisation, dict):
            continue
        identifiers = [organisation.get(k, "") for k in ("name", "slug", "login")]
        if any(isinstance(v, str) and v.casefold() == "applicreation0-web"
               for v in identifiers):
            print("Organisation correspondante : applicreation0-web.")
            move_url = organisation.get("move_url")
            if isinstance(move_url, str) and move_url.startswith("https://sdk.quranlab.ai/"):
                print("Lien officiel de déplacement :", move_url)
            stop("Décision du développeur nécessaire. Aucun déplacement effectué.")
    current = setup.get("key")
    if isinstance(current, dict):
        packages = current.get("package_names")
        if isinstance(packages, list) and packages and APP not in packages:
            stop("La clé est déjà associée à un autre identifiant. Aucune modification.")
    props = ROOT / "local.properties"
    lines = props.read_text().splitlines() if props.exists() else []
    existing = next((line.split("=", 1)[1].strip() for line in lines
                     if line.startswith("QURANLAB_KEY=")), "")
    existing = existing or os.environ.get("QURANLAB_KEY", "")
    # Collect key before POST to avoid leaving an interrupted registration.
    key = existing or getpass.getpass("Clé d'application Quran Lab (qlk_v1_) : ").strip()
    if not key.startswith("qlk_v1_"):
        stop("La clé d'application est requise.")
    target = ROOT / SKILL
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(raw)
    print("Skill enregistré : " + SKILL)
    print("3/4 — Enregistrement de l'application de développement.")
    registered = call(token, "/v1/setup", {
        "tool": TOOL, "skill": SKILL,
        "key": {"name": "Quran Haafidh, Android, development", "type": "apps",
                "environment": "development", "package_names": [APP]}})
    if registered.get("attached"):
        key = registered.get("key_value")
        if not isinstance(key, str) or not key.startswith("qlk_v1_"):
            stop("Une clé existante est attachée ; valeur indisponible. Arrêt.")
    print("Application Android de test enregistrée.")
    print("4/4 — Configuration locale et CI.")
    if not existing or existing != key or not props.exists():
        lines = [line for line in lines if not line.startswith("QURANLAB_KEY=")]
        lines.append("QURANLAB_KEY=" + key)
        fd = os.open(props, os.O_CREAT | os.O_WRONLY | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as out:
            out.write("\n".join(lines) + "\n")
        os.chmod(props, 0o600)
    if git("status", "--porcelain", "--untracked-files=all", "--", "local.properties").stdout.strip():
        stop("Arrêt : configuration locale visible par Git.")
    print("QURANLAB_KEY LOCALE OK")
    try:
        gh = subprocess.run(["gh", "secret", "set", "QURANLAB_KEY", "--repo", REPO],
                            input=key, text=True, capture_output=True, timeout=30)
        print("SECRET GITHUB OK" if gh.returncode == 0 else
              "SECRET GITHUB NON ENREGISTRÉ (permissions CLI à vérifier)")
    except (OSError, subprocess.TimeoutExpired):
        print("SECRET GITHUB NON ENREGISTRÉ")
    print("SETUP CODE 75 OK — SDK et lancement restent à qualifier.")

if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, urllib.error.URLError):
        stop("Échec du contrôle de configuration. Aucun secret affiché.")
