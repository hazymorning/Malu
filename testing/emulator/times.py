"""Sums up the starts: times.py <folder>"""
import glob, os, re, statistics, sys


def ms(text):
    found = re.match(r"\+?(?:(\d+)s)?(\d+)ms", text)
    return int(found[1] or 0) * 1000 + int(found[2])


for path in sorted(glob.glob(os.path.join(sys.argv[1], "*.log"))):
    text = open(path, errors="replace").read()
    print("==", os.path.basename(path))
    for what in ("Displayed", "Fully drawn"):
        found = [ms(each) for each in re.findall(rf"{what} io\.github\.hazymorning\.zuhause/[^:]+: (\S+)", text)]
        if found:
            print(f"{what:12} n={len(found)} median={statistics.median(found):.0f} min={min(found)} max={max(found)} all={found}")
    marks = {}
    for start in text.split("==== start")[1:]:
        seen = set()
        for at, what in re.findall(r"MaluStart\s*: (\d+) (.*)", start):
            what = re.sub(r"^asked (.*)", lambda m: "asked " + re.sub(r"[0-9a-f]{16,}", "#", m[1]), what)
            if what.startswith("now") or what in seen:
                continue
            seen.add(what)
            marks.setdefault(what, []).append(int(at))
    for what, at in sorted(marks.items(), key=lambda each: statistics.median(each[1])):
        print(f"{statistics.median(at):7.0f} {what} (n={len(at)}, {min(at)}–{max(at)})")
