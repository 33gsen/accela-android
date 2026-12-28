"""Portable Python port of Goldberg's generate_interfaces_x64 / x32.

Produces the same `steam_interfaces.txt` that `generate_interfaces_x64 <file>`
writes for a steam_api DLL/SO (x64 and x32 builds of the tool use the same
pattern set and output order -- verified on the Thor / host against
generate_interfaces_x64 on several real DLLs).

Exact semantics reproduced from the Goldberg tool:
  * For each pattern (in the fixed order printed by the tool), find all
    non-overlapping regex matches in the raw file bytes.
  * Patterns have no word boundaries: "XSTEAMAPPS_INTERFACE_VERSION99" matches
    "STEAMAPPS_INTERFACE_VERSION99"; trailing digits are consumed greedily.
  * Output preserves pattern order first, then occurrence order inside the
    file; duplicates are preserved (no de-duplication).
  * Output file is newline separated with trailing newline (empty file if no
    match).
"""
import os
import re

# Pattern list in the exact order used by generate_interfaces_x64 (captured
# from the tool's own "Searching for '...'" debug output).
PATTERNS = [
    rb"STEAMAPPS_INTERFACE_VERSION\d+",
    rb"STEAMAPPLIST_INTERFACE_VERSION\d+",
    rb"STEAMAPPTICKET_INTERFACE_VERSION\d+",
    rb"SteamClient\d+",
    rb"STEAMCONTROLLER_INTERFACE_VERSION",
    rb"SteamController\d+",
    rb"SteamFriends\d+",
    rb"SteamGameServerStats\d+",
    rb"SteamGameCoordinator\d+",
    rb"SteamGameServer\d+",
    rb"STEAMHTMLSURFACE_INTERFACE_VERSION_\d+",
    rb"STEAMHTTP_INTERFACE_VERSION\d+",
    rb"SteamInput\d+",
    rb"STEAMINVENTORY_INTERFACE_V\d+",
    rb"SteamMatchMakingServers\d+",
    rb"SteamMatchMaking\d+",
    rb"SteamMatchGameSearch\d+",
    rb"SteamParties\d+",
    rb"STEAMMUSIC_INTERFACE_VERSION\d+",
    rb"STEAMMUSICREMOTE_INTERFACE_VERSION\d+",
    rb"SteamNetworkingMessages\d+",
    rb"SteamNetworkingSockets\d+",
    rb"SteamNetworkingUtils\d+",
    rb"SteamNetworking\d+",
    rb"STEAMPARENTALSETTINGS_INTERFACE_VERSION\d+",
    rb"STEAMREMOTEPLAY_INTERFACE_VERSION\d+",
    rb"STEAMREMOTESTORAGE_INTERFACE_VERSION\d+",
    rb"STEAMSCREENSHOTS_INTERFACE_VERSION\d+",
    rb"STEAMTIMELINE_INTERFACE_V\d+",
    rb"STEAMUGC_INTERFACE_VERSION\d+",
    rb"SteamUser\d+",
    rb"STEAMUSERSTATS_INTERFACE_VERSION\d+",
    rb"SteamUtils\d+",
    rb"STEAMVIDEO_INTERFACE_V\d+",
    rb"STEAMUNIFIEDMESSAGES_INTERFACE_VERSION\d+",
    rb"SteamMasterServerUpdater\d+",
]
_COMPILED = [re.compile(p) for p in PATTERNS]

# Self-test vector: order check (STEAMAPPS before SteamClient), occurrence
# order, greedy digits and no left boundary requirement.
_SELFTEST_INPUT = (
    b"xx\x00SteamClient999\x00STEAMAPPS_INTERFACE_VERSION12\x00"
    b"SteamClient001junk\x00XSTEAMAPPLIST_INTERFACE_VERSION001\x00"
    b"SteamUser023\x00STEAMUGC_INTERFACE_VERSION021\x00"
)
_SELFTEST_EXPECTED = [
    "STEAMAPPS_INTERFACE_VERSION12",
    "STEAMAPPLIST_INTERFACE_VERSION001",
    "SteamClient999",
    "SteamClient001",
    "STEAMUGC_INTERFACE_VERSION021",
    "SteamUser023",
]


def generate_interfaces(data: bytes):
    """Return the list of interface strings for raw DLL/SO bytes."""
    out = []
    for rx in _COMPILED:
        for m in rx.finditer(data):
            out.append(m.group(0).decode("ascii"))
    return out


def generate_interfaces_from_file(path: str):
    with open(path, "rb") as fh:
        return generate_interfaces(fh.read())


def format_interfaces(items):
    if not items:
        return ""
    return "\n".join(items) + "\n"


def write_interfaces(path: str, items):
    parent = os.path.dirname(os.path.abspath(path))
    if parent:
        os.makedirs(parent, exist_ok=True)
    with open(path, "w", encoding="ascii", newline="\n") as fh:
        fh.write(format_interfaces(items))


def selftest() -> bool:
    return generate_interfaces(_SELFTEST_INPUT) == _SELFTEST_EXPECTED
