"""Structured errors and stable exit codes for the ACCELA engine CLI.

Exit code contract (documented in engine/INTEGRATION.md):
  0    success
  2    usage / argument error
  3    zip or LUA parsing error (invalid/missing zip, no LUA, invalid LUA)
  4    depot selection / manifest error (unknown depot, missing manifest, appid mismatch)
  5    download failure (DepotDownloader error / network) or Steam PICS unreachable (`info`)
  6    steamless failure (hard error; "no DRM" is NOT an error)
  7    goldberg failure (hard error; "no steam_api" is NOT an error)
  10   runtime / environment error (dotnet missing, health check failed)
  130  cancelled (SIGINT/SIGTERM)
"""

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_ZIP = 3
EXIT_LUA = 3
EXIT_DEPOT = 4
EXIT_DOWNLOAD = 5
EXIT_STEAMLESS = 6
EXIT_GOLDBERG = 7
EXIT_RUNTIME = 10
EXIT_CANCELLED = 130

EXIT_CODES = {
    "E_OK": EXIT_OK,
    "E_USAGE": EXIT_USAGE,
    "E_ZIP": EXIT_ZIP,
    "E_LUA": EXIT_LUA,
    "E_DEPOT": EXIT_DEPOT,
    "E_DOWNLOAD": EXIT_DOWNLOAD,
    "E_STEAM": EXIT_DOWNLOAD,
    "E_APPINFO": EXIT_DEPOT,
    "E_STEAMLESS": EXIT_STEAMLESS,
    "E_GOLDBERG": EXIT_GOLDBERG,
    "E_RUNTIME": EXIT_RUNTIME,
    "E_CANCELLED": EXIT_CANCELLED,
    "E_INTERNAL": EXIT_RUNTIME,
}


class EngineError(Exception):
    """Error that maps to a stable code + exit code and is emitted as ERROR <json>."""

    def __init__(self, code: str, message: str, details=None, exit_code=None):
        super().__init__(message)
        self.code = code
        self.message = message
        self.details = details or {}
        self.exit_code = exit_code if exit_code is not None else EXIT_CODES.get(code, EXIT_RUNTIME)

    def to_dict(self):
        return {"code": self.code, "message": self.message, "details": self.details}


class Cancelled(Exception):
    """Raised by signal handlers to unwind and kill children cleanly."""
