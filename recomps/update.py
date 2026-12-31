#!/usr/bin/env python3
"""Refreshes recomps.json: asks GitHub about every project in seed.json (some thirty small requests).

The app reads recomps.json only. A project that fails to answer keeps what was known about it.
Needs GITHUB_TOKEN, or the gh command signed in.
"""
import concurrent.futures
import datetime
import json
import os
import pathlib
import re
import subprocess
import sys
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
BATCH = 10
FIELDS = """nameWithOwner stargazerCount isArchived
releases(first:10,orderBy:{field:CREATED_AT,direction:DESC}){nodes{tagName isPrerelease isDraft publishedAt
releaseAssets(first:30){nodes{name size downloadCount downloadUrl digest}}}}"""
OTHER_CPU = re.compile(r"x86|armv7|armeabi|arm32|v7a|i686", re.I)
UNWANTED = re.compile(r"debug|unsigned|androidtest", re.I)


def token():
    return os.environ.get("GITHUB_TOKEN") or subprocess.run(
        ["gh", "auth", "token"], capture_output=True, text=True, check=True).stdout.strip()


def ask(repos, auth):
    parts = []
    for i, repo in enumerate(repos):
        owner, name = repo.split("/")
        parts.append(f"r{i}:repository(owner:{json.dumps(owner)},name:{json.dumps(name)}){{{FIELDS}}}")
    request = urllib.request.Request(
        "https://api.github.com/graphql", json.dumps({"query": "{" + " ".join(parts) + "}"}).encode(),
        {"Authorization": "bearer " + auth, "User-Agent": "recomps-list"})
    with urllib.request.urlopen(request, timeout=40) as answer:
        data = json.load(answer).get("data") or {}
    return {repo: data.get(f"r{i}") for i, repo in enumerate(repos) if whole(data.get(f"r{i}"))}


def whole(repo):
    """GitHub cuts an answer it finds too heavy and leaves holes in it. Those don't count as answers."""
    releases = ((repo or {}).get("releases") or {}).get("nodes")
    return releases is not None and all(
        r and (r["releaseAssets"] or {}).get("nodes") is not None and all(r["releaseAssets"]["nodes"]) for r in releases)


def ask_all(repos, auth):
    """Whatever comes back with holes is asked again, fewer at a time."""
    answers = {}
    for size in (BATCH, 3, 1):
        left = [r for r in repos if r not in answers]
        with concurrent.futures.ThreadPoolExecutor(4) as pool:
            groups = [pool.submit(ask, left[i:i + size], auth) for i in range(0, len(left), size)]
            for group in groups:
                try:
                    answers.update(group.result())
                except (OSError, ValueError) as problem:
                    print("no answer for a group:", problem, file=sys.stderr)
    return answers


def apks(release):
    return [a for a in release["releaseAssets"]["nodes"] if a["name"].lower().endswith(".apk")]


def pick_apk(assets, pattern=None):
    """The one for a 64-bit ARM phone. None when they are all for something else.

    A project that publishes several apps has a pattern in seed.json saying which one is this game's.
    """
    if pattern:
        assets = [a for a in assets if re.search(pattern, a["name"])] or assets
    fit = [a for a in assets if "arm64" in a["name"].lower() or not OTHER_CPU.search(a["name"])]
    fit = [a for a in fit if not UNWANTED.search(a["name"])] or fit
    return max(fit, key=lambda a: ("arm64" in a["name"].lower(), "universal" not in a["name"].lower(),
                                   a["downloadCount"], a["size"]), default=None)


def pick_release(repo, pattern=None):
    """Newest finished release with a usable APK, or the newest test one when that is all there is."""
    releases = sorted((r for r in repo["releases"]["nodes"] if not r["isDraft"]), key=lambda r: r["publishedAt"], reverse=True)
    usable = [(r, pick_apk(apks(r), pattern)) for r in releases]
    usable = [(r, a) for r, a in usable if a]
    return next((x for x in usable if not x[0]["isPrerelease"]), usable[0] if usable else None)


def entry(seed, repo):
    chosen = pick_release(repo, seed.get("apk")) if repo else None
    if not chosen:
        return None
    release, apk = chosen
    out = {k: seed[k] for k in ("name", "line", "needs", "take", "clean", "screens", "package", "signer") if seed.get(k)}
    if "{package}" in out.get("take", {}).get("to", ""):
        out["take"] = {**out["take"], "to": out["take"]["to"].replace("{package}", out["package"])}
    out.update(repo=repo["nameWithOwner"], by=repo["nameWithOwner"].split("/")[0], stars=repo["stargazerCount"],
               downloads=sum(a["downloadCount"] for r in repo["releases"]["nodes"] for a in apks(r)),
               version=release["tagName"], date=release["publishedAt"][:10], test=release["isPrerelease"],
               apk={"url": apk["downloadUrl"], "size": apk["size"]})
    if (apk.get("digest") or "").startswith("sha256:"):
        out["apk"]["sha256"] = apk["digest"][7:]
    if seed.get("apk"):
        out["pick"] = seed["apk"]
    if repo["isArchived"]:
        out["archived"] = True
    return out


def order(versions):
    """What ACCELA can complete first, then what only asks for a Steam sign-in, then what people use most."""
    def effort(needs):
        return 0 if needs in ("windows", "linux", "mac", "none") else 1 if needs == "account" else 2
    return sorted(versions, key=lambda v: (effort(v["needs"]), v.get("archived", False), -v["downloads"], v["repo"].lower()))


def build(seeds, answers, before):
    games, lost = {}, []
    for seed in seeds:
        key, repo = str(seed["appid"]), answers.get(seed["repo"])
        made = entry(seed, repo)
        if not made and not repo:
            old = before.get(key, {}).get("versions", [])
            made = next((v for v in old if v["repo"].lower() == seed["repo"].lower()), None)
        if not made:
            lost.append(seed["repo"])
            continue
        versions = games.setdefault(key, {"name": seed["game"], "versions": []})["versions"]
        if all(v["repo"].lower() != made["repo"].lower() for v in versions):
            versions.append(made)
    for game in games.values():
        game["versions"] = order(game["versions"])
    return dict(sorted(games.items(), key=lambda g: int(g[0]))), lost


def main():
    seeds = json.loads((HERE / "seed.json").read_text())
    target = HERE / "recomps.json"
    before = json.loads(target.read_text())["games"] if target.exists() else {}
    answers = ask_all(sorted({s["repo"] for s in seeds}), token())
    if not answers:
        sys.exit("GitHub did not answer; recomps.json stays as it was")
    games, lost = build(seeds, answers, before)
    text = json.dumps({"schema": 1, "updated": datetime.date.today().isoformat(), "games": games}, ensure_ascii=False, indent=1)
    temporary = target.with_suffix(".tmp")
    temporary.write_text(text + "\n")
    temporary.replace(target)
    print(f"{len(games)} games, {sum(len(g['versions']) for g in games.values())} versions; without an APK now: {len(lost)}")
    for repo in lost:
        print("  ", repo)


if __name__ == "__main__":
    main()
