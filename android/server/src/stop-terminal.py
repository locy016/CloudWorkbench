"""Reap sandbox children left after Codex has terminated a specific terminal."""
import os
import re
import signal
import sys
import time
from pathlib import Path


def belongs_to_tool(environ, thread, item):
    fields = environ.split(b'\0')
    return (b'CODEX_THREAD_ID=' + thread in fields and
            b'CODEX_TOOL_CALL_ID=' + item in fields)


def remaining(thread, item, terminate):
    found = False
    for path in Path('/proc').iterdir():
        if not path.name.isdecimal():
            continue
        try:
            if path.stat().st_uid != os.getuid() or b'/codex.slice/' not in (path / 'cgroup').read_bytes():
                continue
            # Pin the PID before checking identity. Never signal by process name or group.
            fd = os.pidfd_open(int(path.name))
            try:
                try:
                    environ = (path / 'environ').read_bytes()
                except PermissionError:
                    # Never touch protected processes whose identity cannot be checked.
                    continue
                if not belongs_to_tool(environ, thread, item):
                    continue
                found = True
                if terminate:
                    signal.pidfd_send_signal(fd, signal.SIGTERM)
            finally:
                os.close(fd)
        except (FileNotFoundError, ProcessLookupError):
            continue
    return found


def stop(thread, item):
    if not re.fullmatch(r'[a-f0-9-]{36}', thread) or not re.fullmatch(r'exec-[a-f0-9-]{36}', item):
        return False
    deadline = time.monotonic() + 2
    thread, item = thread.encode('ascii'), item.encode('ascii')
    if remaining(thread, item, True):
        while remaining(thread, item, False):
            if time.monotonic() >= deadline:
                return False
            time.sleep(0.08)
    return True


if __name__ == '__main__':
    sys.exit(0 if stop(*sys.argv[1:]) else 1)
