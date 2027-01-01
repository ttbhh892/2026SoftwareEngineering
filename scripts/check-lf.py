"""Validate UTF-8/LF text files tracked by Git. Binary attributes are excluded."""
from pathlib import Path
import subprocess
import sys

paths = subprocess.check_output(["git", "ls-files", "-z"]).decode("utf-8").split("\0")
errors = []
for name in filter(None, paths):
    path = Path(name)
    if not path.is_file():
        continue
    attribute = subprocess.check_output(["git", "check-attr", "text", "--", name]).decode("utf-8").strip()
    if attribute.endswith(": unset"):
        continue
    data = path.read_bytes()
    if b"\0" in data:
        continue
    if b"\r" in data:
        errors.append(name + ": contains CR or CRLF")
    if data.startswith(b"\xef\xbb\xbf"):
        errors.append(name + ": UTF-8 BOM")
    try:
        data.decode("utf-8")
    except UnicodeDecodeError:
        errors.append(name + ": is not UTF-8")
if errors:
    print("\n".join(errors))
    sys.exit(1)
print("Tracked text files use UTF-8 without BOM and LF line endings.")
