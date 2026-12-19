#!/usr/bin/env python3
"""MM-P72A (Dec 19): the tutorial and tester guide pages on the account site come from their Markdown in docs/launch,
so Tyler reviews one text and the page always says the same. Run after changing either file:
    python3 tools/launch-pages.py          (writes web/account/get/tutorial/ and web/account/get/testers/)
    python3 tools/launch-pages.py --check  (fails when a page is out of date)
Only the Markdown these two files use: # and ## headings, paragraphs, - and 1. lists, **bold** and [links](url).
No inline script or style, as the account site's test requires."""
import html, re, sys, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
PAGES = [
    ("docs/launch/TUTORIAL.md", "web/account/get/tutorial/index.html", "Tutorial", "Your first ten minutes with Mess Machine."),
    ("docs/launch/TESTER-GUIDE.md", "web/account/get/testers/index.html", "Tester guide", "How to join the Mess Machine test on Google Play and send notes."),
]

def inline(t):
    t = html.escape(t, quote=False)
    t = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", t)
    return re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", r'<a href="\2">\1</a>', t)

def body(md):
    out, para, lst = [], [], None
    def flush():
        nonlocal para, lst
        if para: out.append("  <p>" + inline(" ".join(para)) + "</p>"); para = []
        if lst: out.append("  </%s>" % lst); lst = None
    for line in md.splitlines():
        s = line.strip()
        m_ul, m_ol = re.match(r"^- (.*)", s), re.match(r"^\d+\. (.*)", s)
        if not s: flush(); continue
        if s.startswith("## "): flush(); slug = re.sub(r"[^a-z0-9]+", "-", s[3:].lower()).strip("-"); out.append('  <h2 id="%s">%s</h2>' % (slug, inline(s[3:]))); continue
        if s.startswith("# "): flush(); out.append("  <h1>" + inline(s[2:]) + "</h1>"); continue
        if m_ul or m_ol:
            kind = "ul" if m_ul else "ol"
            if para: out.append("  <p>" + inline(" ".join(para)) + "</p>"); para = []
            if lst != kind:
                if lst: out.append("  </%s>" % lst)
                out.append("  <%s>" % kind); lst = kind
            out.append("    <li>" + inline((m_ul or m_ol).group(1)) + "</li>"); continue
        if lst: out.append("  </%s>" % lst); lst = None
        para.append(s)
    flush()
    return "\n".join(out)

def page(src, title, desc):
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title} · Mess Machine</title>
<meta name="description" content="{html.escape(desc)}">
<link rel="stylesheet" href="/mm.css">
<script src="/config.js" defer></script>
<script src="/mm.js" defer></script>
</head>
<body>
<a class="skip" href="#main">Skip to the page</a>
<header class="rail"><a class="brand" href="/get/">Mess Machine</a><span class="rail-sub">{title}</span></header>
<main id="main" class="read legal">
<!-- Made by tools/launch-pages.py from {src}. Change the Markdown, then run the script. -->
{body((ROOT / src).read_text(encoding="utf-8"))}
  <div class="tray"><div class="keys stack"><a class="key go wide" href="/get/">Back to the download page</a></div></div>
</main>
<footer><div class="in">
  <nav aria-label="Pages"><a href="/get/">Get the app</a><a href="/get/tutorial/">Tutorial</a><a href="/get/testers/">Tester guide</a><a href="/privacy/">Privacy</a><a href="/terms/">Terms</a><a href="/delete/">Delete your account</a></nav>
  <p>Mess Machine by <span data-mm-developer></span>. Help: <span data-mm-support></span></p>
</div></footer>
</body>
</html>
"""

stale = []
for src, dst, title, desc in PAGES:
    want = page(src, title, desc)
    p = ROOT / dst
    if "--check" in sys.argv:
        if not p.exists() or p.read_text(encoding="utf-8") != want: stale.append(dst)
    else:
        p.parent.mkdir(parents=True, exist_ok=True); p.write_text(want, encoding="utf-8"); print("wrote", dst)
if stale: print("out of date (run python3 tools/launch-pages.py):", ", ".join(stale)); sys.exit(1)
