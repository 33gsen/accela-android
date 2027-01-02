#!/usr/bin/env python3
"""Makes games.json: the Steam games with Denuvo or with an anti-cheat, by their number there.

ACCELA warns before it downloads one of them. It also reads the game's store page at that moment, so this
list is for what Steam doesn't say, and for when Steam doesn't answer. A game is in it when any of these says so:

  - the game's page in the Steam store (kept in store.json; `--store` walks through the store again)
  - the Steam curator "Denuvo Games", which also follows the games that took it out
  - AreWeAntiCheatYet (MIT), a list of anti-cheats kept by its community

`update.py` asks the last two, and reads again the pages of the listed games and of the ones people are buying and
playing now, where the new ones show up: about ten minutes. `update.py --store` goes much further down the store:
about half an hour. GitHub runs the first every day and the second every Sunday (.github/workflows/protection.yml).
A source that doesn't answer stops everything, and the list stays as it was.
"""
import concurrent.futures
import datetime
import gzip
import html
import json
import pathlib
import re
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
STORE = "https://store.steampowered.com"
CURATOR = STORE + "/curator/26095454-Denuvo-Games/ajaxgetfilteredrecommendations/render/?query=&start=%d&count=100"
ANTICHEATS = "https://raw.githubusercontent.com/AreWeAntiCheatYet/AreWeAntiCheatYet/HEAD/games.json"
LISTS = "https://api.steampowered.com/IStoreQueryService/Query/v1/?input_json="
#: How far down the store to go, in Steam's own orders: (order, tags, how many).
BEST_SELLERS, POPULAR, MULTIPLAYER = 11, 10, "3859"
TODAY = ((BEST_SELLERS, [], 1000), (POPULAR, [], 1000))
WALK = ((BEST_SELLERS, [], 6000), (POPULAR, [], 2000), (BEST_SELLERS, [MULTIPLAYER], 5000))
HEADERS = {
    "User-Agent": "Mozilla/5.0", "Accept-Encoding": "gzip",
    "Cookie": "birthtime=0; lastagecheckage=1-0-1990; wants_mature_content=1",
}

#: Anti-cheats that stop a game from opening where they can't run. The others only watch online matches.
#: The same list is in the app (GameProtection.kt).
HARD = re.compile(
    r"easy ?anti|\beac\b|battl ?eye|xigncode|game ?guard|nprotect|anti-?cheat expert|\bace\b|ricochet|javelin|ea anti|"
    r"hackshield|x-?trap|denuvo|nexon|equ8|faceit|uncheater|hyperion|zakynthos|krafton|neac|sard\b|tenprotect|crackproof", re.I)
SAME = {
    "vac (valve anti-cheat)": "VAC", "valve anti-cheat": "VAC", "valve anti-cheat (vac)": "VAC", "punkbuster": "PunkBuster",
    "ricochet anti-cheat": "RICOCHET", "ricochet": "RICOCHET", "anti-cheat expert (ace)": "Anti-Cheat Expert",
    "ea javelin anticheat": "EA Javelin", "ea anticheat": "EA Javelin", "battleye": "BattlEye", "uncheater": "UNCHEATER",
    "easy anti-cheat": "Easy Anti-Cheat", "easyanticheat": "Easy Anti-Cheat", "easy anticheat": "Easy Anti-Cheat",
    "crackproof": "CrackProof", "denuvo": "Denuvo Anti-Cheat", "ngs": "Nexon Game Security", "ace": "Anti-Cheat Expert",
    "ea anti cheat": "EA Javelin", "enforcer": "Enforcer Anti-Cheat",
}
#: These never stop a game by themselves, however dead its servers are.
MILD = re.compile(r"^(vac|punkbuster|fairfight)$", re.I)
NAMELESS = re.compile(r"unknown|custom|in-?house|^none$|^n/?a$|^anti-? ?cheat$", re.I)
NOT_ONE = "PlayStation Overlay"
LONGEST_NAME = 32


def get(url, tries=5):
    for turn in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS), timeout=30) as answer:
                body = answer.read()
                if answer.headers.get("Content-Encoding") == "gzip":
                    body = gzip.decompress(body)
                return answer.geturl(), body.decode("utf8", "replace")
        except urllib.error.HTTPError as problem:
            if problem.code == 404 or turn == tries - 1:
                raise
            busy = problem.code in (403, 429)
            if busy:
                print("Steam asks for a pause", file=sys.stderr, flush=True)
            time.sleep(60 if busy else 3 * (turn + 1))
        except OSError:
            if turn == tries - 1:
                raise
            time.sleep(3 * (turn + 1))


def words(markup):
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", markup))).strip()


def named(name):
    """One name for each anti-cheat, however it was written; None when it says nothing."""
    name = re.sub(r"\s+", " ", re.sub("[®™]", "", name)).strip(" -")
    name = name if name.lower() in SAME else re.sub(r" ?\([^)]*\)$", "", name)
    # Some publishers write a whole explanation there.
    return None if not name or len(name) > LONGEST_NAME or NAMELESS.search(name) else SAME.get(name.lower(), name)


def page(body):
    """What a store page says; None when it isn't a game's page (taken down, or not sold in this country)."""
    title = re.search(r'id="appHubAppName"[^>]*>([^<]+)<', body)
    if not title:
        return None
    drm = [words(x) for x in re.findall(r'class="DRM_notice"\s*>(.*?)</div>', body, re.S)]
    drm = " ".join(x for x in drm if "DRM" in x)
    sections = re.findall(r'class="anticheat_section([^"]*)".*?class="anticheat_name"\s*>(.*?)(?:<span|</div>)', body, re.S)
    names = [named(words(name)) for _, name in sections]
    # Steam tried these on its own Linux machine, and the anti-cheat didn't let the game run.
    refused = "TestResult_UnsupportedAntiCheat" in body
    return {
        "name": html.unescape(title[1]).strip(),
        "denuvo": bool(re.search("denuvo", re.sub(r"denuvo anti-?cheat", "", drm, flags=re.I), re.I)),
        "antiCheat": sorted({n for n in names if n}),
        "online": bool(sections) or refused,
        "hard": refused or any("nonkernel" not in kind for kind, _ in sections),
    }


def look(appid):
    where, body = get(f"{STORE}/app/{appid}/?l=english")
    return page(body) if f"/app/{appid}" in where else None


def look_all(ids, known, save):
    """Reads the pages of [ids] into [known]. A page that is gone keeps what it used to say."""
    lock, done, failed = threading.Lock(), 0, []
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        turns = {pool.submit(look, i): i for i in ids}
        for turn in concurrent.futures.as_completed(turns):
            appid = turns[turn]
            try:
                says = turn.result()
            except OSError as problem:
                failed.append(appid)
                print("no answer for", appid, problem, file=sys.stderr)
                continue
            with lock:
                done += 1
                if says and (says["denuvo"] or says["online"]):
                    known[appid] = says
                elif says:
                    known.pop(appid, None)
                if done % 250 == 0:
                    print(done, "of", len(ids), "·", len(known), "with something", flush=True)
                    save()
    save()
    return failed


def popular(walk):
    found = {}
    for order, tags, most in walk:
        for start in range(0, most, 1000):
            filters = {"released_only": True, "type_filters": {"include_games": True}}
            if tags:
                filters["tagids_must_match"] = [{"tagids": tags}]
            query = {"query": {"start": start, "count": 1000, "sort": order, "filters": filters},
                     "context": {"language": "english", "country_code": "US"}}
            answer = json.loads(get(LISTS + urllib.parse.quote(json.dumps(query)))[1])["response"]
            found.update(dict.fromkeys(str(game["appid"]) for game in answer["ids"]))
    print(len(found), "games to look at in the store", flush=True)
    return list(found)


def curator():
    """{appid: (name, True while the game has Denuvo)}"""
    games, start, total = {}, 0, 1
    while start < total:
        answer = json.loads(get(CURATOR % start)[1])
        total = answer["total_count"]
        games.update(reviews(answer["results_html"]))
        start += 100
    if len(games) < total * 0.9:
        raise SystemExit(f"The curator's list came with {len(games)} of {total} games.")
    return games


def reviews(body):
    games = {}
    for part in re.split(r'class="recommendation"', body)[1:]:
        appid = re.search(r'data-ds-appid="(\d+)"', part)
        text = re.search(r'recommendation_desc">\s*(.*?)\s*</div>', part, re.S)
        name = re.search(r"/app/\d+/([^/?\"]+)", part)
        if appid and text:
            gone = re.match(r"(no longer|not) using denuvo", words(text[1]), re.I)
            games[appid[1]] = ((name[1] if name else "").replace("_", " "), not gone)
    return games


def community(entries):
    """{appid: (name, anti-cheats, status)}"""
    games = {}
    for entry in entries:
        appid = str((entry.get("storeIds") or {}).get("steam") or "")
        listed = [a for a in entry.get("anticheats") or () if a != NOT_ONE]
        if appid.isdigit() and listed:
            names = sorted({n for n in map(named, listed) if n})
            games[appid] = (entry["name"], names, entry["status"])
    return games


def merge(store, denuvo, anticheats):
    """Whoever says a game has it is believed; what only the curator knows is that Denuvo is gone."""
    games = {}
    for appid in set(store) | set(denuvo) | set(anticheats):
        says = store.get(appid) or {}
        name, has = denuvo.get(appid, ("", False))
        listed = anticheats.get(appid)
        names = {n.lower(): n for n in (*(listed[1] if listed else ()), *says.get("antiCheat", ()))}.values()
        game = {"name": says.get("name") or (listed[0] if listed else name)}
        if says.get("denuvo") or has:
            game["denuvo"] = True
        if listed or says.get("online"):
            game["antiCheat"] = sorted(names, key=lambda n: (not HARD.search(n), n.lower()))
            stops = listed and listed[2] in ("Broken", "Denied") and not (names and all(map(MILD.match, names)))
            if not (says.get("hard") or stops or any(map(HARD.search, names))):
                game["onlineOnly"] = True
        if len(game) > 1:
            games[appid] = game
    return dict(sorted(games.items(), key=lambda g: int(g[0])))


def write(path, data):
    """One game a line, so that a change can be read."""
    head = {k: v for k, v in data.items() if k != "games"}
    lines = ",\n".join(f"{json.dumps(k)}:{json.dumps(v, ensure_ascii=False, separators=(',', ':'))}" for k, v in data["games"].items())
    path.write_text(json.dumps(head)[:-1] + (", " if head else "") + '"games":{\n' + lines + "\n}}\n", encoding="utf8")


def main():
    kept = HERE / "store.json"
    store = json.loads(kept.read_text("utf8"))["games"] if kept.exists() else {}
    save = lambda: write(kept, {"games": dict(sorted(store.items(), key=lambda g: int(g[0])))})
    denuvo, anticheats = curator(), community(json.loads(get(ANTICHEATS)[1]))
    print(len(denuvo), "from the curator,", len(anticheats), "from AreWeAntiCheatYet", flush=True)
    ids = dict.fromkeys([*store, *denuvo, *anticheats])
    ids.update(dict.fromkeys(popular(WALK if "--store" in sys.argv else TODAY)))
    failed = look_all(list(ids), store, save)
    if len(failed) > len(ids) * 0.02:
        raise SystemExit(f"{len(failed)} of {len(ids)} pages didn't answer: the list stays as it was.")
    games = merge(store, denuvo, anticheats)
    before = json.loads((HERE / "games.json").read_text("utf8"))["games"] if (HERE / "games.json").exists() else {}
    if len(games) < len(before) * 0.9:
        raise SystemExit(f"{len(games)} games where there were {len(before)}: something is wrong, the list stays as it was.")
    now = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    write(HERE / "games.json", {"version": 1, "updated": now, "games": games})
    print(len(games), "games:", sum("denuvo" in g for g in games.values()), "with Denuvo,",
          sum("antiCheat" in g for g in games.values()), "with an anti-cheat,", sum("onlineOnly" in g for g in games.values()), "of them mild")


if __name__ == "__main__":
    main()
