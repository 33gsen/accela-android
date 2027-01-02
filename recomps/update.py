#!/usr/bin/env python3
"""Refreshes the two lists the app reads, asking GitHub about every project in them.

seed.json        -> recomps.json  games that are on Steam, by their number there
seed-others.json -> others.json   every other game, by a key of its own ("x-..."), with its art and genres

They are apart because ACCELA 1.8.0 only knows the first and refuses a file over 512 KB.
A project that fails to answer keeps what was known about it.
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
import threading
import time
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
BATCH = 10
FIELDS = """nameWithOwner stargazerCount isArchived
releases(first:10,orderBy:{field:CREATED_AT,direction:DESC}){nodes{tagName isPrerelease isDraft publishedAt
releaseAssets(first:30){nodes{name size downloadCount downloadUrl digest}}}}"""
OTHER_CPU = re.compile(r"x86|armv7|armeabi|arm32|v7a|i686", re.I)
OLD_APP_LIMIT = 512 * 1024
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


def ask_all(repos, auth, pause=60, rounds=12):
    """Goes on from where it stopped until everybody answered.

    What comes back with holes is asked again, fewer at a time. When GitHub asks for a pause (too much at once)
    nothing else is sent until it is over."""
    answers, size = {}, BATCH
    for _ in range(rounds):
        left = [r for r in repos if r not in answers]
        if not left:
            break
        stopped, holes = threading.Event(), False

        def group(some):
            if stopped.is_set():
                return None
            try:
                return ask(some, auth)
            except (OSError, ValueError) as problem:
                if getattr(problem, "code", None) in (403, 429):
                    stopped.set()
                    return None
                print("no answer for a group:", problem, file=sys.stderr)
                return {}

        with concurrent.futures.ThreadPoolExecutor(3) as pool:
            for some in pool.map(group, [left[i:i + size] for i in range(0, len(left), size)]):
                holes = holes or some == {} or bool(some) and len(some) < size
                answers.update(some or {})
        if stopped.is_set():
            print(f"{len(answers)} of {len(repos)} answered, GitHub asked for a pause", file=sys.stderr)
            time.sleep(pause)
        elif size == 1:
            break
        elif holes:
            size = max(1, size // 3)
    return answers


def apks(release):
    return [a for a in release["releaseAssets"]["nodes"] if a["name"].lower().endswith(".apk")]


def pick_apk(assets, pattern=None):
    """The one for a 64-bit ARM phone. None when they are all for something else.

    A project that publishes several apps has a pattern in seed.json saying which one is this game's.
    """
    if pattern:
        assets = [a for a in assets if re.search(pattern, a["name"])]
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
    out = {k: seed[k] for k in ("name", "line", "needs", "take", "also", "wants", "clean", "screens", "package", "signer") if seed.get(k)}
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
    """What ACCELA can complete first, then what only asks for a Steam sign-in, then what people use most.

    `also` is what the person still has to get or do by hand."""
    def effort(version):
        needs = version["needs"]
        if version.get("also"):
            return 2
        return 0 if needs in ("windows", "linux", "mac", "none") else 1 if needs == "account" else 2
    return sorted(versions, key=lambda v: (effort(v), v.get("archived", False), -v["downloads"], v["repo"].lower()))


def build(seeds, answers, before, about=None):
    """[about] has the art and the genres of the games Steam knows nothing about."""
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
        versions = games.setdefault(key, {"name": seed["game"], **(about or {}).get(key, {}), "versions": []})["versions"]
        if all(v["repo"].lower() != made["repo"].lower() for v in versions):
            versions.append(made)
    for game in games.values():
        game["versions"] = order(game["versions"])
    return dict(sorted(games.items(), key=lambda g: (int(g[0]) if g[0].isdigit() else 0, g[0]))), lost


def text(games, now):
    """One game per line: small, and a change still reads well in the history."""
    def small(value):
        return json.dumps(value, ensure_ascii=False, separators=(",", ":"))
    lines = ",\n".join(f"{small(key)}:{small(game)}" for key, game in games.items())
    return f'{{"schema":1,"updated":{small(now)},"games":{{\n{lines}\n}}}}\n'


def known(target):
    return json.loads(target.read_text())["games"] if target.exists() else {}


def main():
    others = json.loads((HERE / "seed-others.json").read_text())
    lists = [(HERE / "recomps.json", json.loads((HERE / "seed.json").read_text()), None),
             (HERE / "others.json", others["versions"], others["games"])]
    answers = ask_all(sorted({s["repo"] for _, seeds, _ in lists for s in seeds}), token())
    if not answers:
        sys.exit("GitHub did not answer; the lists stay as they were")
    # With the time: the app takes a list only when it is newer than its own, and two may go out on one day.
    now = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%MZ")
    made = [(target, *build(seeds, answers, known(target), about)) for target, seeds, about in lists]
    size = len(text(made[0][1], now).encode())
    if size >= OLD_APP_LIMIT:
        sys.exit(f"recomps.json would have {size} bytes and ACCELA 1.8.0 stops reading it at {OLD_APP_LIMIT}")
    for target, games, lost in made:
        temporary = target.with_suffix(".tmp")
        temporary.write_text(text(games, now))
        temporary.replace(target)
        print(f"{target.name}: {len(games)} games, {sum(len(g['versions']) for g in games.values())} versions, "
              f"{target.stat().st_size} bytes; without an APK now: {len(lost)}")
        for repo in lost:
            print("  ", repo)


if __name__ == "__main__":
    main()
