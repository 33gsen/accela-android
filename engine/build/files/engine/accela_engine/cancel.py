"""Cooperative cancellation for SIGTERM/SIGINT (app cancels a queued job)."""
import signal

CANCEL_REQUESTED = False


def _handler(signum, frame):  # noqa: ARG001
    global CANCEL_REQUESTED
    CANCEL_REQUESTED = True


def install():
    global CANCEL_REQUESTED
    CANCEL_REQUESTED = False
    for sig in (signal.SIGTERM, signal.SIGINT, signal.SIGHUP):
        try:
            signal.signal(sig, _handler)
        except (ValueError, OSError):
            pass


def reset():
    global CANCEL_REQUESTED
    CANCEL_REQUESTED = False


def request():
    """Cancel from inside the engine (e.g. nobody is reading its output any more)."""
    global CANCEL_REQUESTED
    CANCEL_REQUESTED = True


def requested():
    return CANCEL_REQUESTED
