#!/usr/bin/env python3
"""Assemble the files that make up an ACCELA GitHub Release.

Usage:
  python3 release/make_release.py \
    --repo 33gsen/accela-android --tag v1.6.0 \
    --version-name 1.6.0 --version-code 16 \
    --apk accela-android/app/build/outputs/apk/release/app-release.apk \
    --out-dir dist \
    --notes-en release/notes/1.6.0.en.md \
    --notes-pt release/notes/1.6.0.pt-BR.md

Writes, under --out-dir:
  Accela.apk        (copy; the stable asset name the app and README expect)
  SHA256SUMS        (<sha256>  Accela.apk, as sha256sum writes it)
  latest.json       (schemaVersion 1; read by the in-app updater)
  release-notes.md  (English + Português body for the GitHub Release page)

The signed APK itself is produced by the Gradle release build and is verified by the workflow
before this script runs. No secrets are involved here.
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import re
import shutil
import sys
from pathlib import Path

APK_NAME = "Accela.apk"
SCHEMA_VERSION = 1
# AppUpdateCodec.MAX_NOTES: anything longer is silently truncated in the app. Fail instead.
MAX_NOTES = 20_000
SEMVER = re.compile(r"^\d+\.\d+\.\d+$")
REPO = re.compile(r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
PUBLISHED_AT = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$")


def fail(message: str) -> None:
    print(f"error: {message}", file=sys.stderr)
    raise SystemExit(1)


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def read_notes(path: Path, language: str) -> str:
    if not path.is_file():
        fail(f"release notes ({language}) not found: {path}")
    text = path.read_text(encoding="utf-8").strip()
    if not text:
        fail(f"release notes ({language}) are empty: {path}")
    if len(text) > MAX_NOTES:
        fail(f"release notes ({language}) are {len(text)} characters; the app caps notes at {MAX_NOTES}")
    return text


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--repo", required=True, help="GitHub owner/name, e.g. 33gsen/accela-android")
    parser.add_argument("--tag", required=True, help="Release tag, e.g. v1.6.0")
    parser.add_argument("--version-name", required=True, help="Android versionName without the v")
    parser.add_argument("--version-code", required=True, type=int, help="Android versionCode")
    parser.add_argument("--apk", required=True, help="Path to the signed release APK")
    parser.add_argument("--out-dir", required=True, help="Directory for the release assets (created)")
    parser.add_argument("--notes-en", required=True, help="English release notes markdown file")
    parser.add_argument("--notes-pt", required=True, help="Português (Brasil) release notes markdown file")
    parser.add_argument(
        "--published-at",
        default=None,
        help="ISO-8601 UTC instant (YYYY-MM-DDTHH:MM:SSZ); defaults to now",
    )
    args = parser.parse_args()

    if not SEMVER.fullmatch(args.version_name):
        fail(f"versionName must be MAJOR.MINOR.PATCH (got {args.version_name!r})")
    if args.tag != f"v{args.version_name}":
        fail(f"tag {args.tag!r} does not match versionName {args.version_name!r}")
    if args.version_code <= 0:
        fail("versionCode must be positive")
    if not REPO.fullmatch(args.repo):
        fail(f"repo must be owner/name (got {args.repo!r})")

    apk = Path(args.apk)
    if not apk.is_file() or apk.stat().st_size == 0:
        fail(f"APK not found or empty: {apk}")

    notes_en = read_notes(Path(args.notes_en), "en")
    notes_pt = read_notes(Path(args.notes_pt), "pt-BR")

    published_at = args.published_at or datetime.datetime.now(datetime.timezone.utc).strftime(
        "%Y-%m-%dT%H:%M:%SZ"
    )
    if not PUBLISHED_AT.fullmatch(published_at):
        fail(f"publishedAt must look like 2026-12-28T18:00:00Z (got {published_at!r})")

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    dest = out_dir / APK_NAME
    if apk.resolve() != dest.resolve():
        shutil.copyfile(apk, dest)

    size = dest.stat().st_size
    sha256 = sha256_file(dest)
    if size == 0:
        fail(f"copied APK is empty: {dest}")

    (out_dir / "SHA256SUMS").write_text(f"{sha256}  {APK_NAME}\n", encoding="utf-8", newline="\n")

    apk_url = f"https://github.com/{args.repo}/releases/download/{args.tag}/{APK_NAME}"
    latest = {
        "schemaVersion": SCHEMA_VERSION,
        "versionName": args.version_name,
        "versionCode": args.version_code,
        "tag": args.tag,
        "apk": APK_NAME,
        "apkUrl": apk_url,
        "sha256": sha256,
        "size": size,
        "publishedAt": published_at,
        "notesEn": notes_en,
        "notesPt": notes_pt,
    }
    (out_dir / "latest.json").write_text(
        json.dumps(latest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n"
    )

    body = f"## English\n\n{notes_en}\n\n## Português (Brasil)\n\n{notes_pt}\n"
    (out_dir / "release-notes.md").write_text(body, encoding="utf-8", newline="\n")

    print(f"{APK_NAME}: {size:,} bytes")
    print(f"sha256: {sha256}")
    print(f"version: {args.version_name} ({args.version_code}), tag {args.tag}")
    print(f"assets: {out_dir}/{APK_NAME}, SHA256SUMS, latest.json (release-notes.md for the body)")


if __name__ == "__main__":
    main()
