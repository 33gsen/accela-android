"""Line-oriented event protocol (stdout + --events-file), aligned with the
Android EngineBridge (ACCELA Android EngineClient v1).

Every event is ONE line, UTF-8, flushed immediately, written both to stdout and
(appended) to --events-file / $ACCELA_EVENTS_FILE:

  PHASE <NAME> [key=value ...]
      NAME in: LENDO_ZIP, BAIXANDO, STEAMLESS, GOLDBERG, FINALIZANDO, CONCLUIDO
      e.g. "PHASE BAIXANDO depot=1002301 index=1 total=4"

  PROGRESS bytes_done=<int> bytes_total=<int> speed=<int> pct=<int> \
           detail=<token> depots_done=<int> depots_total=<int>
      speed is bytes/second; detail is a single token (underscores, no spaces),
      e.g. "depot_1002301"; pct is 0..100 (monotonic non-decreasing).

  LOG module=<module> level=<INFO|OK|WARN|ERROR|DEBUG> message=<free text to EOL>
      e.g. "LOG module=core.depot level=INFO message=Depot 1002301 complete: 1.5 MB"

  DONE <json object>     final line on success (single line, compact JSON)
  FAILED <json object>   final line on failure: {"code","title","message","details","elapsed_ms"}

`list`, `--health` and `--version` print pure JSON to stdout instead.

The app should create/truncate a fresh events file per job and tail it; the
engine opens it in append mode and flushes every line, so it works both in
proot mode (stdout streams) and in root+chroot mode (PServerExec buffers stdout).
"""
import json
import os
import select
import sys
import time

MAX_LOG_LEN = 2000
LEVELS = {"INFO", "OK", "WARN", "ERROR", "DEBUG"}


def clean_text(text) -> str:
    s = str(text)
    s = s.replace("\r", " ").replace("\n", " ")
    s = "".join(ch if (ch >= " " or ch == "\t") else " " for ch in s)
    s = s.strip()
    if len(s) > MAX_LOG_LEN:
        s = s[: MAX_LOG_LEN - 3] + "..."
    return s


def _token(value) -> str:
    """Make a single whitespace-free key=value token."""
    s = clean_text(value)
    return s.replace(" ", "_") if s else ""


class EventSink:
    def __init__(self, events_file=None, to_stdout=True, stdout=None):
        self.to_stdout = to_stdout
        self.stdout = stdout if stdout is not None else sys.stdout
        self.events_file = events_file
        self._fh = None
        self._last_progress = -1
        self._last_progress_time = 0.0
        self._closed = False
        self.last_progress_pct = 0
        if events_file:
            parent = os.path.dirname(os.path.abspath(events_file))
            if parent:
                os.makedirs(parent, exist_ok=True)
            # Append: the app should use a fresh/truncated file per job.
            self._fh = open(events_file, "a", encoding="utf-8", buffering=1)

    def close(self):
        if self._closed:
            return
        self._closed = True
        if self._fh is not None:
            try:
                self._fh.flush()
                self._fh.close()
            except OSError:
                pass
            self._fh = None

    def reader_gone(self) -> bool:
        """True once the app closed its end of our stdout pipe.

        proot ignores SIGTERM, so a job cancelled from the app is only noticed here. Checked while
        waiting for the downloader too: a single big file can go minutes without printing a line.
        """
        if not self.to_stdout:
            return False
        try:
            poller = select.poll()
            poller.register(self.stdout.fileno(), 0)
            return any(ev & select.POLLERR for _, ev in poller.poll(0))
        except (OSError, ValueError, AttributeError):
            return False

    def emit(self, line: str):
        data = line.rstrip("\n") + "\n"
        if self.to_stdout:
            try:
                self.stdout.write(data)
                self.stdout.flush()
            except (BrokenPipeError, OSError):
                pass
        if self._fh is not None:
            try:
                self._fh.write(data)
                self._fh.flush()
            except OSError:
                pass

    # --- typed events -----------------------------------------------------
    def phase(self, name: str, **extra):
        """Emit PHASE <NAME> [key=value ...]. Names are upper-case (LENDO_ZIP, ...)."""
        parts = ["PHASE", clean_text(name).upper().replace(" ", "_")]
        for k, v in extra.items():
            if v is None:
                continue
            parts.append(f"{k}={_token(v)}")
        self.emit(" ".join(parts))

    def log(self, text, module="engine", level="INFO"):
        msg = clean_text(text)
        if not msg:
            return
        lvl = (level or "INFO").upper()
        if lvl not in LEVELS:
            lvl = "INFO"
        self.emit(f"LOG module={_token(module) or 'engine'} level={lvl} message={msg}")

    def progress(self, pct, force=False, bytes_done=None, bytes_total=None,
                 speed=None, detail=None, depots_done=None, depots_total=None, **extra):
        try:
            pct_f = float(pct)
        except (TypeError, ValueError):
            return
        pct_i = int(max(0, min(100, round(pct_f))))
        now = time.monotonic()
        if pct_i < self._last_progress:
            pct_i = self._last_progress
        if not force and pct_i == self._last_progress:
            return
        self._last_progress = pct_i
        self._last_progress_time = now
        self.last_progress_pct = pct_i
        parts = ["PROGRESS"]
        if bytes_done is not None:
            parts.append("bytes_done=%d" % int(bytes_done))
        if bytes_total is not None:
            parts.append("bytes_total=%d" % int(bytes_total))
        if speed is not None:
            parts.append("speed=%d" % int(speed))
        parts.append("pct=%d" % pct_i)
        if detail is not None:
            parts.append("detail=%s" % (_token(detail) or "download"))
        if depots_done is not None:
            parts.append("depots_done=%d" % int(depots_done))
        if depots_total is not None:
            parts.append("depots_total=%d" % int(depots_total))
        for k, v in extra.items():
            if v is not None:
                parts.append(f"{k}={_token(v)}")
        self.emit(" ".join(parts))

    def done(self, payload: dict):
        self.emit("DONE " + json.dumps(payload, ensure_ascii=False, separators=(",", ":")))

    def failed(self, code: str, message: str, title=None, details=None, elapsed_ms=None):
        """Emit FAILED <json>; compatible with the app's EngineEvent.Failed."""
        payload = {
            "code": code,
            "title": clean_text(title or title_for_code(code)),
            "message": clean_text(message),
            "details": details or {},
        }
        if elapsed_ms is not None:
            payload["elapsed_ms"] = int(elapsed_ms)
        self.emit("FAILED " + json.dumps(payload, ensure_ascii=False, separators=(",", ":")))


TITLES = {
    "E_USAGE": "Parâmetros inválidos",
    "E_ZIP": "Zip inválido",
    "E_LUA": "LUA inválido",
    "E_DEPOT": "Seleção de depots inválida",
    "E_DOWNLOAD": "Falha ao baixar depots",
    "E_STEAMLESS": "Falha no Steamless",
    "E_GOLDBERG": "Falha no Goldberg",
    "E_RUNTIME": "Motor indisponível",
    "E_CANCELLED": "Tarefa cancelada",
    "E_INTERNAL": "Erro interno do motor",
}


def title_for_code(code: str) -> str:
    return TITLES.get(code, "Falha no motor")


def json_dumps_pretty(obj) -> str:
    return json.dumps(obj, ensure_ascii=False, indent=2)
